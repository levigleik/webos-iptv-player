package com.lennylxx.iptv.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.lennylxx.iptv.tv.core.designsystem.theme.IptvTheme
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.LivePlaybackStatus
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import com.lennylxx.iptv.tv.core.player.PlayerUiState
import com.lennylxx.iptv.tv.core.player.SharedPlayerSession
import com.lennylxx.iptv.tv.feature.player.PlayerScreen
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The next episode's card over the credits (`next episode card` in `player.test.ts`). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextEpisodeCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val osdMs = 5000L
    private val peekMs = AppConfig.Player.NEXT_EPISODE_PEEK_MS
    private var state by mutableStateOf(at(1700))
    private val steps = mutableListOf<Int>()
    private var exits = 0

    private fun episode(id: String) = VodQueueItem(
        url = "http://host/$id.mp4", title = "Show Alpha", poster = "", accountId = "acc1", itemId = id, kind = ResumeKind.EPISODE,
    )

    // A radio stream draws no video surface, which this test has no use for.
    private fun at(secs: Long) = PlayerUiState(
        status = LivePlaybackStatus.PLAYING, activeVod = episode("e1"), isLive = false, isRadio = true,
        positionMs = secs * 1000, durationMs = 1_800_000,
    )

    private fun press(key: Key) {
        composeRule.onRoot().performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
        pass(100)
    }

    private fun pass(ms: Long) = composeRule.mainClock.advanceTimeBy(ms)
    private fun card() = composeRule.onNodeWithTag("next-episode")

    @Before
    fun setUp() {
        composeRule.mainClock.autoAdvance = false
        val session = SharedPlayerSession(ApplicationProvider.getApplicationContext(), OkHttpClient())
        composeRule.setContent {
            IptvTheme {
                PlayerScreen(
                    playerSession = session, playerState = state, channels = emptyList(), favoriteKeys = emptySet(),
                    osdTimeoutMs = osdMs, nextEpisode = episode("e2"), onSelectChannel = {}, onStepChannel = {},
                    onToggleFavorite = {}, onSelectAspectRatio = {}, onSelectAudioTrack = {}, onSelectSubtitleTrack = {},
                    onStepEpisode = { steps += it }, onOpenGuide = {}, onOpenSettings = {}, onDigitPressed = {},
                    onExitPlayer = { exits++ },
                )
            }
        }
        pass(osdMs + 500) // the OSD shown at the start has gone
    }

    private fun enterCredits() {
        composeRule.runOnIdle { state = at(1760) }
        composeRule.waitForIdle()
        pass(200)
    }

    @Test
    fun `shows by itself for a moment, then only with the OSD`() {
        card().assertDoesNotExist()
        enterCredits()
        card().assertIsNotSelected()
        pass(peekMs)
        card().assertDoesNotExist()
        press(Key.DirectionDown) // offered but hidden: brings the OSD back first
        card().assertIsNotSelected()
        pass(osdMs + 500)
        card().assertDoesNotExist()
    }

    @Test
    fun `takes OK only after Down, and Up gives the keys back`() {
        enterCredits()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        card().assertIsSelected()
        press(Key.DirectionUp)
        card().assertIsNotSelected()
        press(Key.DirectionCenter)
        assertEquals(emptyList<Int>(), steps)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(1), steps)
    }

    @Test
    fun `Back puts the focused card away before leaving`() {
        enterCredits()
        press(Key.DirectionDown)
        press(Key.Back)
        card().assertDoesNotExist()
        assertEquals(0, exits)
        press(Key.Back)
        assertEquals(1, exits)
    }

    @Test
    fun `playing the next episode drops a seek still waiting to land`() {
        enterCredits()
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(1), steps)
        press(Key.Back) // a pending seek would take this one
        assertEquals(1, exits)
    }
}
