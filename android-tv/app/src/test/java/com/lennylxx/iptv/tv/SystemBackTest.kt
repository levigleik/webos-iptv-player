package com.lennylxx.iptv.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class SystemBackTest {
    @Test
    fun `system Back never falls through to the platform`() {
        assertEquals(SystemBack.LEFT_TO_SCREEN, systemBackAction(hasSubScreenOrModal = true))
        assertEquals(SystemBack.REVEAL_DRAWER, systemBackAction(hasSubScreenOrModal = false))
    }
}
