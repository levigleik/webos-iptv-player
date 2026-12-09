package com.lennylxx.iptv.tv.core.parsers

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SubtitleAndMpdParserTest {

    @Test
    fun `parses SRT, WebVTT, ASS and shifts subtitle offset`() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,000
            <i>Hello</i> world
        """.trimIndent()
        val srtCues = SubtitleParsers.parseSrt(srt)
        assertEquals(1, srtCues.size)
        assertEquals(1500L, srtCues[0].startMs)
        assertEquals("Hello world", srtCues[0].text)

        val shifted = SubtitleParsers.shiftOffset(srtCues, 500L)
        assertEquals(2000L, shifted[0].startMs)
        assertEquals(4500L, shifted[0].endMs)

        val vtt = """
            WEBVTT

            00:02.000 --> 00:05.500
            Line one
        """.trimIndent()
        val vttCues = SubtitleParsers.parseWebVtt(vtt)
        assertEquals(1, vttCues.size)
        assertEquals(2000L, vttCues[0].startMs)

        val ass = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:03.25,0:00:06.00,Default,,0,0,0,,{\an8}First\NSecond
        """.trimIndent()
        val assCues = SubtitleParsers.parseAss(ass)
        assertEquals(1, assCues.size)
        assertEquals(3250L, assCues[0].startMs)
        assertEquals("First\nSecond", assCues[0].text)

        val srtWithSpacedBlankLines = "1\n00:00:01,000 --> 00:00:02,000\n{\\an8}First\n   \n2\n00:00:03,000 --> 00:00:04,500\nSecond\n"
        val spacedCues = SubtitleParsers.parseSrt(srtWithSpacedBlankLines)
        assertEquals(2, spacedCues.size)
        assertEquals("First", spacedCues[0].text)
        assertEquals(8, spacedCues[0].alignment)
        assertEquals("Second", spacedCues[1].text)
    }

    @Test
    fun `extracts first subtitle entry from zip archive`() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.putNextEntry(ZipEntry("readme.txt"))
            zos.write("ignore".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("track1.srt"))
            zos.write("1\n00:00:01,000 --> 00:00:02,000\nHi\n".toByteArray())
            zos.closeEntry()
        }
        val extracted = ArchiveExtractor.extractFirstSubtitleFromZip(bos.toByteArray())
        assertEquals("track1.srt", extracted?.fileName)
        assertTrue(SubtitleDecoder.decode(extracted!!.bytes).contains("Hi"))
    }

    @Test
    fun `parses MPD DRM schemes, tracks, and timeshift window`() {
        val mpd = """
            <MPD type="dynamic" timeShiftBufferDepth="PT1H30M">
              <Period>
                <AdaptationSet contentType="audio" lang="l1">
                  <ContentProtection schemeIdUri="${MpdManifestParser.WIDEVINE_SCHEME}"/>
                  <Label>Track 1</Label>
                </AdaptationSet>
                <AdaptationSet contentType="text" mimeType="text/vtt" lang="l2">
                  <Role value="subtitle"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val parsed = MpdManifestParser.parse(mpd)
        assertTrue(parsed.isDynamic)
        assertEquals(5400.0, parsed.timeShiftBufferDepthSecs!!, 0.01)
        assertTrue(MpdManifestParser.WIDEVINE_SCHEME in parsed.drmSchemeIds)
        assertEquals("Track 1", parsed.audioTracks.firstOrNull()?.label)
        assertEquals("l2", parsed.subtitleTracks.firstOrNull()?.language)
    }

    @Test
    fun `streams Xtream VOD catalog JSON in batches`() = runTest {
        val payload = """
            [
              {"stream_id": 10, "name": "Movie Alpha", "stream_icon": "http://host/p1.jpg", "rating": "8.1", "category_id": "1", "container_extension": "mp4", "added": "1700000000", "tmdb": "123"},
              {"stream_id": 11, "name": "Movie Bravo", "stream_icon": "http://host/p2.jpg", "rating": "7.5", "category_id": "2", "container_extension": "mkv"}
            ]
        """.trimIndent()
        val batches = mutableListOf<Int>()
        val count = JsonCatalogStreamParser.streamVodItems(
            input = ByteArrayInputStream(payload.toByteArray(StandardCharsets.UTF_8)),
            accountId = "acc1",
            batchSize = 1,
        ) { batch -> batches.add(batch.size) }

        assertEquals(2, count)
        assertEquals(listOf(1, 1), batches)
    }

    @Test
    fun `parses full ASS document styles, colors, alignment, pos, and skips vector drawings`() {
        val ass = """
            [Script Info]
            PlayResX: 1920
            PlayResY: 1080

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Default,Arial,48,&H0000FFFF,&H000000FF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,3,1,2,20,20,30,1

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 1,0:00:01.00,0:00:05.00,Default,,0,0,0,,{\an8\pos(960,120)\i1}Top line\NSecond
            Dialogue: 0,0:00:02.00,0:00:04.00,Default,,0,0,0,,{\p1}m 0 0 l 100 0 100 100{\p0}
        """.trimIndent()

        val doc = SubtitleParsers.parseAssDocument(ass)
        assertEquals(1920, doc.playResX)
        assertEquals(1080, doc.playResY)
        assertEquals(1, doc.cues.size) // drawing skipped
        val cue = doc.cues[0]
        assertEquals("Top line\nSecond", cue.text)
        assertEquals(8, cue.alignment)
        assertEquals(960f, cue.posX!!, 0.01f)
        assertEquals(120f, cue.posY!!, 0.01f)
        assertTrue(cue.bold)
        assertTrue(cue.italic)
        assertEquals(0xFFFFFF00.toInt(), cue.primaryColorArgb) // &H0000FFFF BGR -> Yellow ARGB

        val activeAt2sWithDelay = SubtitleParsers.activeCuesAt(doc.cues, positionMs = 2000L, offsetMs = 1500L)
        assertTrue(activeAt2sWithDelay.isEmpty()) // cue delayed by +1.5s starts at 2.5s
        val activeAt3sWithDelay = SubtitleParsers.activeCuesAt(doc.cues, positionMs = 3000L, offsetMs = 1500L)
        assertEquals(1, activeAt3sWithDelay.size)
    }
}
