package com.lennylxx.iptv.tv.core.designsystem

import com.lennylxx.iptv.tv.core.designsystem.theme.IptvThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IptvThemesTest {

    @Test
    fun `registry exposes all 15 webOS themes with unique ids`() {
        assertEquals(15, IptvThemes.all.size)
        assertEquals(15, IptvThemes.all.map { it.id }.toSet().size)
        assertTrue(IptvThemes.isValidTheme("midnight"))
        assertTrue(IptvThemes.isValidTheme("cobalt-slate"))
        assertFalse(IptvThemes.isValidTheme("nonexistent"))
    }

    @Test
    fun `light theme flags match webOS config`() {
        val lightIds = IptvThemes.all.filter { it.isLight }.map { it.id }.toSet()
        assertEquals(setOf("daylight", "pastel-latte", "paper-light"), lightIds)
    }

    @Test
    fun `text size normalization clamps invalid values to 100`() {
        assertEquals(80, IptvThemes.normalizeTextSize(80))
        assertEquals(150, IptvThemes.normalizeTextSize(150))
        assertEquals(100, IptvThemes.normalizeTextSize(999))
    }
}
