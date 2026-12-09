package com.lennylxx.iptv.tv.core.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleManagerTest {

    @Test
    fun `supports all 11 webOS locales plus system`() {
        assertEquals(11, LocaleManager.supportedLocales.size)
        assertTrue(LocaleManager.isValidPreference("system"))
        assertTrue(LocaleManager.isValidPreference("pt-BR"))
        assertTrue(LocaleManager.isValidPreference("zh-CN"))
        assertFalse(LocaleManager.isValidPreference("xx-YY"))
        assertEquals("system", LocaleManager.normalizePreference("invalid"))
    }
}
