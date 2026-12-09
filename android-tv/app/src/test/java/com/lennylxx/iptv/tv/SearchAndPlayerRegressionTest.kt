package com.lennylxx.iptv.tv

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import com.lennylxx.iptv.tv.core.designsystem.components.TvFocusableSurface
import com.lennylxx.iptv.tv.core.designsystem.components.WebFocusBox
import com.lennylxx.iptv.tv.core.designsystem.components.focusBlocked
import com.lennylxx.iptv.tv.core.designsystem.theme.IptvTheme
import com.lennylxx.iptv.tv.core.model.AppSection
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.feature.navigation.HiddenSideDrawer
import com.lennylxx.iptv.tv.feature.player.RadioPresentation
import com.lennylxx.iptv.tv.feature.search.SearchScreen
import com.lennylxx.iptv.tv.feature.search.movieKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SearchAndPlayerRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val movies = listOf(
        VodItem("acc1", "m1", "Movie Alpha", categoryId = "1"),
        VodItem("acc1", "m2", "Movie Bravo", categoryId = "1"),
    )

    // The player acts on OK's press; the release then clicked the first item
    // of the panel it opened (subtitle sync reset its offset).
    @Test
    fun `a release without a press does not click`() {
        var webClicks = 0
        var tvClicks = 0
        val web = FocusRequester()
        val tv = FocusRequester()
        var target by mutableStateOf(web)
        composeRule.setContent {
            IptvTheme {
                Column {
                    // Like the player: OK's press opens a panel and moves focus into it.
                    Box(
                        Modifier
                            .testTag("opener")
                            .size(10.dp)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionCenter) target.requestFocus()
                                ev.type == KeyEventType.KeyDown
                            }
                            .focusable(),
                    )
                    WebFocusBox(onClick = { webClicks++ }, modifier = Modifier.focusRequester(web)) { Text("Web") }
                    TvFocusableSurface(onClick = { tvClicks++ }, modifier = Modifier.focusRequester(tv)) { Text("Tv") }
                }
            }
        }
        for (next in listOf(web, tv)) {
            target = next
            composeRule.onNodeWithTag("opener").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
            composeRule.waitForIdle()
        }
        assertEquals(0, webClicks)
        assertEquals(0, tvClicks)
        // A full press on the item itself still clicks.
        composeRule.runOnIdle { web.requestFocus() }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(1, webClicks)
    }

    // Back on a result closed the whole search; webOS goes up to the box first.
    @Test
    fun `back from a result returns to the box before closing`() {
        var closed = 0
        composeRule.setContent { IptvTheme { search(query = "movie", onClose = { closed++ }) } }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Movie Alpha").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.Back) }
        composeRule.waitForIdle()
        assertEquals(0, closed)
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.Back) }
        composeRule.waitForIdle()
        assertEquals(1, closed)
    }

    // Picking a recent search dropped the panel with its focused tile inside;
    // the keys were lost (Down did nothing).
    @Test
    fun `picking a recent search focuses the first result`() {
        composeRule.setContent {
            IptvTheme {
                var query by remember { mutableStateOf("") }
                SearchScreen(
                    query = query,
                    isPreloadingCatalog = false,
                    recentSearches = listOf("alpha"),
                    movieResults = if (query.isBlank()) emptyList() else movies,
                    seriesResults = emptyList(),
                    channelResults = emptyList(),
                    includeChannels = false,
                    onQueryChange = { query = it },
                    onCommitQuery = { query = it },
                    onClearHistory = {},
                    onOpenMovie = {},
                    onOpenSeries = {},
                    onOpenChannel = {},
                    onRevealDrawer = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("alpha").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        // As on webOS, the first result takes the keys.
        composeRule.onNodeWithText("Movie Alpha").assertIsFocused()
    }

    // Back from a result's page reopened the search on the box, not the result.
    @Test
    fun `the search reopens on the result whose page was open`() {
        var opened: VodItem? = null
        composeRule.setContent {
            IptvTheme { search(query = "movie", returnKey = movieKey(movies[1]), onOpenMovie = { opened = it }) }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Movie Bravo").assertIsFocused()
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals("m2", opened?.streamId)
    }

    // The section under the search box stayed focusable: arrows slipped into it.
    @Test
    fun `a blocked layer takes no focus from requests or arrows`() {
        val base = FocusRequester()
        val top = FocusRequester()
        composeRule.setContent {
            Box {
                Box(Modifier.focusBlocked(true)) {
                    Box(Modifier.testTag("base").size(40.dp).focusRequester(base).focusable())
                }
                Box(Modifier.testTag("top").padding(top = 60.dp, start = 60.dp).size(40.dp).focusRequester(top).focusable())
            }
        }
        composeRule.runOnIdle { top.requestFocus() }
        composeRule.runOnIdle { base.requestFocus() }
        composeRule.onNodeWithTag("base").assertIsNotFocused()
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("base").assertIsNotFocused()
    }

    // While the menu slid out, its tabs still took Down and switched the section.
    @Test
    fun `the section menu takes no keys while it slides out`() {
        val focusedSections = mutableListOf<AppSection>()
        var visible by mutableStateOf(true)
        composeRule.setContent {
            IptvTheme {
                HiddenSideDrawer(
                    visible = visible,
                    activeSection = AppSection.HOME,
                    sections = listOf(AppSection.HOME, AppSection.MOVIES, AppSection.SERIES),
                    xtreamAccounts = emptyList(),
                    selectedAccountId = null,
                    parentalUnlocked = false,
                    onSelectSection = {},
                    onSelectAccount = {},
                    onLockParentalNow = {},
                    onDismissToContent = {},
                    onBackPressedInDrawer = {},
                    onFocusSection = { focusedSections += it },
                )
            }
        }
        composeRule.waitForIdle()
        focusedSections.clear()
        composeRule.mainClock.autoAdvance = false
        visible = false
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.mainClock.advanceTimeBy(50)
        assertTrue(focusedSections.toString(), focusedSections.isEmpty())
        composeRule.mainClock.autoAdvance = true
    }

    // The radio screen printed the raw status enum ("PLAYING").
    @Test
    fun `the radio screen shows the channel without a raw status`() {
        composeRule.setContent {
            IptvTheme { RadioPresentation(channel = Channel(id = "ch1", name = "Alpha Radio", group = "g", url = "http://host/a")) }
        }
        composeRule.onNodeWithText("Alpha Radio").assertExists()
        composeRule.onNodeWithText("PLAYING").assertDoesNotExist()
    }

    @androidx.compose.runtime.Composable
    private fun search(
        query: String,
        returnKey: String? = null,
        onClose: () -> Unit = {},
        onOpenMovie: (VodItem) -> Unit = {},
    ) {
        SearchScreen(
            query = query,
            isPreloadingCatalog = false,
            recentSearches = emptyList(),
            movieResults = movies,
            seriesResults = emptyList(),
            channelResults = emptyList(),
            includeChannels = false,
            onQueryChange = {},
            onCommitQuery = {},
            onClearHistory = {},
            onOpenMovie = onOpenMovie,
            onOpenSeries = {},
            onOpenChannel = {},
            onRevealDrawer = {},
            onClose = onClose,
            returnKey = returnKey,
        )
    }
}
