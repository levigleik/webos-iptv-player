package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.OnlineSubtitleResult
import com.lennylxx.iptv.tv.core.model.ParentalConcealMode
import com.lennylxx.iptv.tv.core.model.ParentalControlConfig
import com.lennylxx.iptv.tv.core.model.ParentalPinThrottle
import com.lennylxx.iptv.tv.core.model.ParentalRuleValue
import com.lennylxx.iptv.tv.core.model.ParentalUnlockDuration
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SubtitleFormat
import com.lennylxx.iptv.tv.core.model.SubtitleProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase5DomainTest {

    @Test
    fun `subtitle search cleans provider titles and ranks preferred language`() {
        val movie = SubtitleSearchDomain.cleanTitle("|BR| Alpha Story (2023) 4K [HDR][L] Dublado", ResumeKind.VOD)
        assertEquals("Alpha Story", movie.title)
        assertEquals(2023, movie.year)

        val episode = SubtitleSearchDomain.cleanTitle("Show Bravo — S01E03 — Pilot", ResumeKind.EPISODE)
        assertEquals("Show Bravo", episode.title)

        assertTrue(SubtitleSearchDomain.langMatches("BR_PT", "pt-BR"))
        assertTrue(SubtitleSearchDomain.langMatches("BRAZILIAN PORTUGUESE", "pt-BR"))
        assertTrue(SubtitleSearchDomain.langMatches("Portuguese", "pt"))
        assertTrue(SubtitleSearchDomain.langMatches("pb", "pt-BR"))
        assertTrue(SubtitleSearchDomain.langMatches("pt-BR", "pt"))
        assertFalse(SubtitleSearchDomain.langMatches("pt-PT", "pt-BR"))
        assertEquals("Português (BR)", SubtitleSearchDomain.languageDisplayName("BRAZILIAN PORTUGUESE"))
        assertEquals(null, SubtitleSearchDomain.normalizeNumericId("0"))
        assertEquals(null, SubtitleSearchDomain.normalizeNumericId("tt0"))
        assertEquals("12345", SubtitleSearchDomain.normalizeNumericId("tt12345"))

        val raw = listOf(
            OnlineSubtitleResult(SubtitleProviderId.ASSRT, "1", "zh-CN", "r1", "a.srt", SubtitleFormat.SRT, downloads = 500),
            OnlineSubtitleResult(SubtitleProviderId.SUBDL, "2", "BR_PT", "r2", "b.srt", SubtitleFormat.SRT, downloads = 20),
            OnlineSubtitleResult(SubtitleProviderId.OPENSUBTITLES, "3", "pt-BR", "r3", "c.srt", SubtitleFormat.SRT, downloads = 80),
        )
        val ranked = SubtitleSearchDomain.rankAndFilter(raw, preferredLanguage = "pt-BR", onlyPreferredLanguage = false)
        assertEquals(listOf("3", "2", "1"), ranked.map { it.id })

        val onlyPref = SubtitleSearchDomain.rankAndFilter(raw, preferredLanguage = "pt-BR", onlyPreferredLanguage = true)
        assertEquals(listOf("3", "2"), onlyPref.map { it.id })
    }

    @Test
    fun `parental PIN hashing verifies correct PIN and escalates lockout throttle after 5 failures`() {
        val record = ParentalPinCrypto.createPin("2468")
        assertTrue(ParentalPinCrypto.verifyPin("2468", record))
        assertFalse(ParentalPinCrypto.verifyPin("0000", record))

        var throttle = ParentalPinThrottle()
        var now = 1_000_000L
        repeat(4) {
            val res = ParentalControlEngine.verifyWithThrottle("1111", record, throttle, now)
            assertFalse(res.accepted)
            assertEquals(0L, res.blockedForMs)
            throttle = res.nextThrottle
        }
        val fifth = ParentalControlEngine.verifyWithThrottle("1111", record, throttle, now)
        assertFalse(fifth.accepted)
        assertEquals(30_000L, fifth.blockedForMs)
        throttle = fifth.nextThrottle

        // Even correct PIN is rejected while locked out
        val duringLockout = ParentalControlEngine.verifyWithThrottle("2468", record, throttle, now + 10_000L)
        assertFalse(duringLockout.accepted)
        assertEquals(20_000L, duringLockout.blockedForMs)

        // After lockout expires, correct PIN succeeds and resets throttle
        val afterLockout = ParentalControlEngine.verifyWithThrottle("2468", record, throttle, now + 35_000L)
        assertTrue(afterLockout.accepted)
        assertEquals(0, afterLockout.nextThrottle.lockouts)
    }

    @Test
    fun `parental rules enforce item allow over group protect, unapproved sources, and hide-locked duration upgrade`() {
        val pin = ParentalPinCrypto.createPin("1234")
        val p1 = PlaylistEntry("p1", "List 1", "http://host/p1.m3u", PlaylistSourceType.URL)
        val groupTarget = ParentalParentTarget.LiveGroup("p1", "Adult 18+")
        val chLocked = Channel(id = "ch1", name = "Alpha", group = "Adult 18+", url = "http://host/a", playlistIds = listOf("p1"))
        val chAllowed = Channel(id = "ch2", name = "Bravo", group = "Adult 18+", url = "http://host/b", playlistIds = listOf("p1"))

        assertTrue(ParentalControlEngine.isSuggestedAdultGroup("Adult 18+"))
        assertFalse(ParentalControlEngine.isSuggestedAdultGroup("Sports HD"))

        val rawCfg = ParentalControlConfig(
            enabled = true,
            pin = pin,
            concealMode = ParentalConcealMode.HIDE_LOCKED,
            unlockDuration = ParentalUnlockDuration.ONCE,
            approvedSources = listOf(ParentalControlEngine.sourceKey(ParentalSourceKind.LIVE, "p1")),
            groupRules = mapOf(groupTarget.targetKey() to ParentalRuleValue.PROTECT),
            itemRules = mapOf(ParentalItemTarget.LiveChannel(ChannelIdentity.channelKey(chAllowed)).targetKey() to ParentalRuleValue.ALLOW),
        )

        val repaired = ParentalControlEngine.repairConfig(rawCfg, listOf(p1))
        assertEquals(ParentalUnlockDuration.FIVE_MINUTES, repaired.unlockDuration)

        assertFalse(ParentalControlEngine.decision(repaired, ParentalControlEngine.liveRequest(chLocked), sessionUnlocked = false).allowed)
        assertTrue(ParentalControlEngine.isConcealed(repaired, ParentalControlEngine.liveRequest(chLocked), sessionUnlocked = false))
        assertTrue(ParentalControlEngine.decision(repaired, ParentalControlEngine.liveRequest(chAllowed), sessionUnlocked = false).allowed)

        // URL change on playlist revokes source approval
        val p1Changed = p1.copy(url = "http://host/p1-new.m3u")
        val relocked = ParentalControlEngine.reviewChangedSources(repaired, listOf(p1), listOf(p1Changed))
        assertTrue(relocked.approvedSources.isEmpty())
    }
}
