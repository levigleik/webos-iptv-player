package com.lennylxx.iptv.tv.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {

    @Test
    fun `orderSections repairs duplicates, unknown ids, and missing sections`() {
        val ordered = AppSection.orderSections(listOf("live", "unknown", "live", "movies"))
        assertEquals(
            listOf(
                AppSection.LIVE,
                AppSection.MOVIES,
                AppSection.HOME,
                AppSection.SERIES,
                AppSection.EPG,
                AppSection.SETTINGS,
            ),
            ordered,
        )
    }

    @Test
    fun `stream info computes resolution labels accurately`() {
        assertEquals("4K", StreamInfo(width = 3840, height = 2160).resolutionLabel)
        assertEquals("1080p", StreamInfo(width = 1920, height = 1080).resolutionLabel)
        assertEquals("720p", StreamInfo(width = 1280, height = 720).resolutionLabel)
        assertEquals("", StreamInfo().resolutionLabel)
    }

    @Test
    fun `dvr window enforces minimum span and live edge threshold`() {
        val shortWindow = DvrWindow(startSecs = 100.0, endSecs = 108.0, currentSecs = 107.0)
        assertFalse(shortWindow.available)

        val liveWindow = DvrWindow(startSecs = 0.0, endSecs = 600.0, currentSecs = 594.0)
        assertTrue(liveWindow.available)
        assertTrue(liveWindow.atLiveEdge)

        val behindWindow = DvrWindow(startSecs = 0.0, endSecs = 600.0, currentSecs = 500.0)
        assertTrue(behindWindow.available)
        assertFalse(behindWindow.atLiveEdge)
    }
}
