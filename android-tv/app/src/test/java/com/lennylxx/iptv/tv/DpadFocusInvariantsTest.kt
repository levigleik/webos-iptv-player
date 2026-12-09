package com.lennylxx.iptv.tv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.lennylxx.iptv.tv.core.designsystem.components.ConfirmationDialog
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.theme.IptvTheme
import com.lennylxx.iptv.tv.core.model.AppSection
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.feature.epg.EpgScreen
import com.lennylxx.iptv.tv.feature.navigation.HiddenSideDrawer
import com.lennylxx.iptv.tv.feature.parental.ParentalPinPromptModal
import com.lennylxx.iptv.tv.feature.player.SubtitleOffsetOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-pad Focus Invariants & Phase 5/6 UI regression test suite (T6.5).
 * Runs headless on Robolectric + Compose UI Test with synthetic identifiers only.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class DpadFocusInvariantsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun watchNextUriRoundTripAndProviderId() {
        val uri = WatchNextPublisher.buildResumeUri("acc1", ResumeKind.EPISODE, "ep42")
        assertEquals("iptvtv://resume/acc1/EPISODE/ep42", uri.toString())

        val parsed = WatchNextPublisher.parseResumeUri(uri)
        assertEquals(Triple("acc1", ResumeKind.EPISODE, "ep42"), parsed)
        assertNull(WatchNextPublisher.parseResumeUri(android.net.Uri.parse("https://host/a")))

        val entry = ResumeEntry(
            accountId = "acc1",
            kind = ResumeKind.VOD,
            itemId = "m1",
            name = "Alpha Movie",
            positionSecs = 120.0,
            durationSecs = 3600.0,
            updatedAt = 1000L,
        )
        assertEquals("acc1:VOD:m1", WatchNextPublisher.internalProviderId(entry))
    }

    @Test
    fun confirmationModalTrapsFocusAndDismissesOnBack() {
        var dismissed = false
        var confirmed = false
        var bgClicked = false

        composeRule.setContent {
            IptvTheme {
                Box {
                    Column {
                        TvFocusableSurface(
                            onClick = { bgClicked = true },
                            modifier = Modifier.testTag("underlying_btn"),
                        ) {
                            Text("Underlying Action")
                        }
                    }
                    ConfirmationDialog(
                        title = "Reset Data",
                        message = "Confirm action?",
                        confirmLabel = "Confirm",
                        cancelLabel = "Cancel",
                        onConfirm = { confirmed = true },
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Focus must stay inside the modal and never leak to the underlying surface.
        composeRule.onNodeWithText("Confirm").assertIsFocused()
        composeRule.onNodeWithTag("underlying_btn").assertIsNotFocused()

        // Trying to move up/left out of the modal keeps focus trapped inside modal.
        composeRule.onNodeWithText("Confirm").performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("underlying_btn").assertIsNotFocused()
        assertTrue(!bgClicked)

        // Back key dismisses cleanly without confirming.
        composeRule.onNodeWithText("Confirm").performKeyInput {
            pressKey(Key.Back)
        }
        composeRule.waitForIdle()
        assertTrue(dismissed)
        assertTrue(!confirmed)
    }

    @Test
    fun hiddenSideDrawerDismissesOnRightAndSignalsBack() {
        var dismissedToContent = false
        var backInDrawer = false
        var selected: AppSection? = null

        val sections = listOf(AppSection.HOME, AppSection.LIVE, AppSection.EPG, AppSection.SETTINGS)
        val accounts = listOf(
            PlaylistEntry("acc1", "Alpha Account", "http://host/a", PlaylistSourceType.XTREAM),
        )

        composeRule.setContent {
            IptvTheme {
                HiddenSideDrawer(
                    visible = true,
                    activeSection = AppSection.LIVE,
                    sections = sections,
                    xtreamAccounts = accounts,
                    selectedAccountId = "acc1",
                    parentalUnlocked = true,
                    onSelectSection = { selected = it },
                    onSelectAccount = {},
                    onLockParentalNow = {},
                    onDismissToContent = { dismissedToContent = true },
                    onBackPressedInDrawer = { backInDrawer = true },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Live").assertIsFocused()

        composeRule.onNodeWithText("Live").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        assertTrue(dismissedToContent)

        composeRule.onNodeWithText("Live").performKeyInput {
            pressKey(Key.Back)
        }
        composeRule.waitForIdle()
        assertTrue(backInDrawer)

        composeRule.onNodeWithText("Settings").performClick()
        assertEquals(AppSection.SETTINGS, selected)
    }

    @Test
    fun parentalPinPromptWorksPurelyWithDpadKeypadAndRespectsLockout() {
        var submittedPin: String? = null
        var dismissed = false

        composeRule.setContent {
            IptvTheme {
                ParentalPinPromptModal(
                    title = "Locked Channel",
                    subtitle = "Enter PIN",
                    blockedUntilMs = 0L,
                    onSubmitPin = { submittedPin = it },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("2").performClick()
        composeRule.onNodeWithText("3").performClick()
        composeRule.onNodeWithText("4").performClick()
        composeRule.waitForIdle()
        assertEquals("1234", submittedPin)

        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun parentalPinPromptBlocksDigitsDuringThrottleLockout() {
        var submittedPin: String? = null

        composeRule.setContent {
            IptvTheme {
                ParentalPinPromptModal(
                    title = "Locked Channel",
                    blockedUntilMs = System.currentTimeMillis() + 60_000L,
                    onSubmitPin = { submittedPin = it },
                    onDismiss = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("2").performClick()
        composeRule.onNodeWithText("3").performClick()
        composeRule.onNodeWithText("4").performClick()
        composeRule.waitForIdle()
        assertNull(submittedPin)
    }

    @Test
    fun subtitleOffsetOverlayStepsInQuarterSecondsAndDismissesOnBack() {
        var lastOffset = 0.0
        var dismissCount = 0

        composeRule.setContent {
            var offset by remember { mutableDoubleStateOf(0.0) }
            IptvTheme {
                SubtitleOffsetOverlay(
                    offsetSecs = offset,
                    onAdjustOffset = { next ->
                        offset = next
                        lastOffset = next
                    },
                    onDismiss = { dismissCount += 1 },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Subtitles late (audio ahead): decrease (-) to show earlier.").assertIsDisplayed()
        composeRule.onNodeWithText("Subtitles early (before speech): increase (+) to delay.").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_offset_adjuster").assertIsFocused()

        // Left/Right on the adjuster nudges immediately by ±0.25s.
        composeRule.onNodeWithTag("subtitle_offset_adjuster").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subtitle_offset_adjuster").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertEquals(0.5, lastOffset, 0.001)

        // Down lands on OK (not Reset), Left moves to Reset, OK resets without closing.
        composeRule.onNodeWithTag("subtitle_offset_adjuster").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("OK").assertIsFocused()

        composeRule.onNodeWithText("OK").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Reset").assertIsFocused()
        composeRule.onNodeWithText("Reset").performClick()
        composeRule.waitForIdle()
        assertEquals(0.0, lastOffset, 0.001)
        assertEquals(0, dismissCount)

        // Right returns to OK; Up returns to adjuster; Left nudges negative; OK closes keeping offset.
        composeRule.onNodeWithText("Reset").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("OK").assertIsFocused()

        composeRule.onNodeWithText("OK").performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subtitle_offset_adjuster").assertIsFocused()
        composeRule.onNodeWithTag("subtitle_offset_adjuster").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        assertEquals(-0.25, lastOffset, 0.001)

        composeRule.onNodeWithTag("subtitle_offset_adjuster").performClick()
        composeRule.waitForIdle()
        assertEquals(-0.25, lastOffset, 0.001)
        assertEquals(1, dismissCount)

        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()
        assertEquals(2, dismissCount)

        composeRule.onNodeWithTag("subtitle_offset_adjuster").performKeyInput { pressKey(Key.Back) }
        composeRule.waitForIdle()
        assertEquals(3, dismissCount)
    }

    @Test
    fun epgScreenExposesColorKeyFreeTodayAndRemindersButtons() {
        var openedReminders = false
        val now = System.currentTimeMillis()
        val channels = listOf(
            Channel(id = "ch1", name = "Alpha TV", url = "http://host/a", group = "News", playlistIds = listOf("p1")),
        )
        val programmes = mapOf(
            "ch1" to listOf(
                Programme(startMs = now - 600_000L, stopMs = now + 1_800_000L, title = "Alpha Evening News"),
            ),
        )

        composeRule.setContent {
            IptvTheme {
                EpgScreen(
                    channels = channels,
                    programmesByEpgId = programmes,
                    catchupProgress = emptyList(),
                    reminders = emptyList(),
                    onWatchLive = {},
                    onPlayCatchup = { _, _ -> },
                    onToggleReminder = { _, _ -> },
                    onOpenReminderManager = { openedReminders = true },
                    onRevealDrawer = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Today").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Reminders").assertIsDisplayed().performClick()
        assertTrue(openedReminders)
    }
}
