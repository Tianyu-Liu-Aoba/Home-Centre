package dev.homecentre

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class WidgetsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun lyricsPreferTimedMatchAndRejectWrongVersions() {
        val reply = """[
            {"trackName":"Test","artistName":"A","duration":201,"plainLyrics":"untimed"},
            {"trackName":"Test","artistName":"B","duration":200,"syncedLyrics":"[00:01]other"},
            {"trackName":"Test","artistName":"A","duration":258,"syncedLyrics":"[00:02]live"},
            {"trackName":"Test","artistName":"A","duration":202,"syncedLyrics":"[00:03]match"}
        ]"""
        val result = matchLyrics(SongKey("Test","A",200), reply)
        org.junit.Assert.assertEquals(listOf(Cue(3000L,"match")), result.cues)
        org.junit.Assert.assertTrue(matchLyrics(SongKey("Test","A",110), reply).message.isNotEmpty())
    }

    @Test fun activeCards() = with(compose) {
        val h = androidx.lifecycle.ViewModelProvider(activity)[Hub::class.java]
        runOnIdle {
            h.adaptive = true
            h.timers = TimerBoard().start(45000L,System.currentTimeMillis())
            h.reply = "Test response"
        }
        waitUntil(5000) { onNodeWithContentDescription("Agent card").isDisplayed() }
        onNodeWithContentDescription("Open Kitchen timer").assertIsDisplayed()
        onNodeWithContentDescription("Agent card").performClick()
        waitUntil(5000) { onNodeWithText("Open chat").isDisplayed() }
        onNodeWithText("Test response").assertDoesNotExist()
        onNodeWithContentDescription("Suggested actions").performClick()
        waitUntil(5000) { onNodeWithContentDescription("Recommendations").isDisplayed() }
    }

    @Test fun addAndRemoveTiles(): Unit = with(compose) {
        val h = androidx.lifecycle.ViewModelProvider(activity)[Hub::class.java]
        val original = h.layout
        try {
            runOnIdle {
                h.layout = CardLayout()
                h.adaptive = true
                h.timers = TimerBoard().start(45000L,System.currentTimeMillis())
            }
            onNodeWithContentDescription("Edit Clock").performTouchInput { longClick() }
            onNodeWithText("Add tile").performClick()
            onNode(hasText("Timer") and hasAnyAncestor(isPopup())).performClick()
            waitUntil(5000) { onNodeWithContentDescription("Remove Timer").isDisplayed() }
            onAllNodesWithContentDescription("Open Kitchen timer").assertCountEquals(1)
            onNodeWithText("Add tile").performClick()
            onNodeWithText("Smart devices").performClick()
            onNodeWithText("Done").performClick()
            runOnIdle {
                check(h.layout.order.takeLast(2) == listOf(TileId.TIMER, TileId.DEVICES))
                check(CardLayout.read(h.storage.value(h.member,"cards")) == h.layout)
            }
            onNodeWithContentDescription("Edit Timer").performTouchInput { longClick() }
            onNodeWithContentDescription("Remove Timer").performClick()
            onNodeWithText("Done").performClick()
            runOnIdle { check(TileId.TIMER !in h.layout.order && TileId.DEVICES in h.layout.order) }
        } finally {
            runOnIdle { h.saveLayout(original) }
        }
    }

    @Test fun editCardsByTouch() = with(compose) {
        val h = androidx.lifecycle.ViewModelProvider(activity)[Hub::class.java]
        val original = h.layout
        try {
            runOnIdle { h.layout = CardLayout(); h.adaptive = false }
            val clock = onNodeWithContentDescription("Edit Clock")
            val media = onNodeWithContentDescription("Edit Media")
            val dy = media.fetchSemanticsNode().boundsInRoot.center.y - clock.fetchSemanticsNode().boundsInRoot.center.y
            clock.performTouchInput {
                down(center)
                advanceEventTime(750)
                moveBy(androidx.compose.ui.geometry.Offset(0f, dy))
                up()
            }
            waitUntil(5000) { onNodeWithText("Reset layout").isDisplayed() }
            onNodeWithContentDescription("Pin Suggestions").performClick()
            onNodeWithContentDescription("Unpin Suggestions").assertExists()
            onNodeWithContentDescription("Resize Media").performTouchInput {
                swipe(center, center + androidx.compose.ui.geometry.Offset(110f, 50f), 500)
            }
            onNodeWithText("Done").performClick()
            runOnIdle {
                check(h.layout.order.first() == TileId.MEDIA)
                check(h.layout.widths.first() > 45)
                check(h.layout.live == LiveCard.SUGGESTIONS)
                check(CardLayout.read(h.storage.value(h.member,"cards")) == h.layout)
                h.adaptive = true
                h.timers = TimerBoard().start(45000L,System.currentTimeMillis())
            }
            onNodeWithContentDescription("Recommendations").assertIsDisplayed()
            onNodeWithContentDescription("Open Kitchen timer").assertDoesNotExist()
        } finally {
            runOnIdle { h.saveLayout(original) }
        }
    }

    @Test fun widgetsAndLauncher(): Unit = with(compose) {
        val h = androidx.lifecycle.ViewModelProvider(activity)[Hub::class.java]
        val member = h.member
        val fonts = h.storage.value(member, "fonts")
        val analogue = h.analogue
        val scheme = h.scheme
        val source = h.accent
        val dynamic = h.dynamic
        // Exercise the suggestions list independent of a real countdown on the tablet.
        runOnIdle { h.adaptive = false; h.layout = CardLayout() }
        try {
            waitUntil(10000) { onAllNodesWithText("AirPlay").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("AirPlay").performClick()
            if (!Casting.enabled(activity)) onNodeWithText("Start AirPlay here").assertIsDisplayed()
            onNodeWithContentDescription("Close").performClick()
            onNodeWithText("Google Cast").performClick()
            if (!Casting.enabled(activity)) onNodeWithText("Start Cast here").assertIsDisplayed()
            onNodeWithContentDescription("Close").performClick()
            onNodeWithContentDescription("Smart devices").performClick()
            waitUntil(5000) { onNodeWithContentDescription("Home Assistant settings").isDisplayed() }
            onNodeWithContentDescription("Widgets").performClick()
            waitUntil(5000) { onNodeWithText("AirPlay").isDisplayed() }
            onNodeWithContentDescription("Recommendations").performTouchInput { swipeUp() }
            waitUntil(5000) { onNodeWithText("Calendars").isDisplayed() }
            onNodeWithContentDescription("Show weather").performClick()
            onNodeWithContentDescription("Show calendar").assertIsDisplayed().performClick()
            onNodeWithContentDescription("Manage calendars").assertIsDisplayed().performClick()
            onNodeWithText("Import .ics").assertExists()
            onNodeWithContentDescription("Close").performClick()
            onNodeWithContentDescription("Appearance").performClick()
            onNodeWithText("Analogue").performClick().assertIsSelected()
            onNodeWithText("Digital").performClick().assertIsSelected()
            onNodeWithText("Pick from wallpaper").performScrollTo().performClick()
            onNodeWithText("Lightest").performClick()
            onNodeWithText("Palette").performScrollTo().performClick()
            onNodeWithText("Expressive").performClick()
            runOnIdle { check(h.accent == 6 && h.scheme == PaletteStyle.EXPRESSIVE) }
            onNodeWithText("Done").performScrollTo().performClick()
            onNodeWithContentDescription("Appearance").performClick()
            onNodeWithText("Typography").performScrollTo().performClick()
            onNodeWithText("Interface").assertIsDisplayed()
            onNodeWithText("Clock & timers").assertIsDisplayed()
            onNodeWithText("Headings").performClick()
            onNodeWithText("System serif").performClick()
            onNodeWithText("System serif").assertIsDisplayed()
            onNodeWithText("Reset fonts").performScrollTo().performClick()
            onNodeWithContentDescription("Close").performClick()
            onNodeWithContentDescription("Control centre").performClick()
            // Only update the test ViewModel. Do not cancel or reschedule a real tablet alarm.
            runOnIdle { h.timers = TimerBoard() }
            onNodeWithText("Timer").performScrollTo().performClick()
            onNodeWithContentDescription("Seconds").performTouchInput { swipeUp() }
            waitForIdle()
            onNodeWithText("15m").performClick()
            waitForIdle()
            onNodeWithContentDescription("Minutes").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "15"))
            onNodeWithContentDescription("Close").performClick()
            onNodeWithContentDescription("Close controls").performClick()
            onNodeWithContentDescription("Apps").performClick()
            onNodeWithContentDescription("Search apps").performTextInput("Clock")
            onNodeWithContentDescription("Clear search").performClick()
            onNodeWithContentDescription("Widgets").performClick()
            waitUntil(8000) { onNodeWithText("AirPlay").isDisplayed() }
            onNodeWithText("AirPlay").assertIsDisplayed()
        } finally {
            runOnIdle {
                h.storage.value(member, "fonts", fonts)
                h.storage.setting(member, "analogue", analogue)
                h.storage.setting(member, "dynamic", dynamic)
                h.storage.value(member, "scheme", scheme.name)
                h.storage.value(member, "accent", source.toString())
            }
        }
    }
}
