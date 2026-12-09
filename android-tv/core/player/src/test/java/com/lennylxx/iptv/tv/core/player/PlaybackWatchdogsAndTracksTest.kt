package com.lennylxx.iptv.tv.core.player

import com.lennylxx.iptv.tv.core.model.AudioPref
import com.lennylxx.iptv.tv.core.model.AudioTrackOption
import com.lennylxx.iptv.tv.core.model.SubtitlePref
import com.lennylxx.iptv.tv.core.model.SubtitleTrackOption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackWatchdogsAndTracksTest {

    @Test
    fun `recovery controller retries live stream up to limit then advances channel`() {
        val controller = PlaybackRecoveryController(maxReconnectAttempts = 2)
        assertEquals(RecoveryAction.RETRY_IN_PLACE, controller.onFailure(isLive = true))
        assertEquals(1, controller.attempts)
        assertEquals(RecoveryAction.RETRY_IN_PLACE, controller.onFailure(isLive = true))
        assertEquals(2, controller.attempts)
        assertEquals(RecoveryAction.ADVANCE_NEXT_CHANNEL, controller.onFailure(isLive = true))
        assertEquals(0, controller.attempts)

        assertEquals(RecoveryAction.REPORT_ERROR, controller.onFailure(isLive = false))
    }

    @Test
    fun `startup watchdog fires after timeout unless cancelled`() = runTest {
        var fired = false
        val watchdog = StartupWatchdog(this, timeoutMs = 15_000L)
        watchdog.start { fired = true }

        advanceTimeBy(10_000L)
        runCurrent()
        assertFalse(fired)

        advanceTimeBy(5_000L)
        runCurrent()
        assertTrue(fired)
    }

    @Test
    fun `stall watchdog fires after consecutive frozen ticks`() = runTest {
        var stalled = false
        val watchdog = StallWatchdog(this, pollMs = 2000L, freezeTicks = 3)
        watchdog.start(
            isPlayingProvider = { true },
            positionMsProvider = { 5000L },
            onStall = { stalled = true },
        )

        // Tick 1 records baseline 5000, ticks 2, 3, 4 are 3 frozen ticks.
        advanceTimeBy(6500L)
        runCurrent()
        assertFalse(stalled)

        advanceTimeBy(2000L)
        runCurrent()
        assertTrue(stalled)
        watchdog.cancel()
    }

    @Test
    fun `track manager matches audio and subtitle preferences by name then language`() {
        val audio = listOf(
            AudioTrackOption(0, "Track 1", language = "l1", name = "Track 1"),
            AudioTrackOption(1, "Track 2", language = "l2", name = "Track 2"),
        )
        assertEquals(1, TrackManager.matchAudioPref(audio, AudioPref(name = "Track 2", lang = "l1")))
        assertEquals(0, TrackManager.matchAudioPref(audio, AudioPref(name = "Missing", lang = "l1")))

        val subs = listOf(
            SubtitleTrackOption(-1, "Off"),
            SubtitleTrackOption(0, "Sub 1", language = "l1", name = "Sub 1"),
        )
        assertEquals(-1, TrackManager.matchSubtitlePref(subs, SubtitlePref(off = true)))
        assertEquals(0, TrackManager.matchSubtitlePref(subs, SubtitlePref(off = false, lang = "l1")))
    }

    @Test
    fun `clearkey json encodes hex keys to base64url jwk format`() {
        val json = MediaSourceFactoryBuilder.buildClearKeyJson(
            mapOf("00112233445566778899aabbccddeeff" to "ffeeddccbbaa99887766554433221100"),
        )
        assertTrue(json.contains("\"kty\":\"oct\""))
        assertTrue(json.contains("\"type\":\"temporary\""))
    }
}
