package dev.homecentre

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class BilibiliNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun opensPlayerFromAppsAndKeepsInputWhenGoingBack(): Unit = with(compose) {
        ActivityScenario.launch(MainActivity::class.java).use {
            onNodeWithContentDescription("Apps").performClick()
            onNodeWithText("Bilibili").performClick()
            waitUntil(10_000) { onAllNodesWithText("Browse Bilibili").fetchSemanticsNodes().isNotEmpty() }
            onNode(hasSetTextAction()).performTextInput("https://example.org/video/BV0000000000")
            onNodeWithText("Watch video").performClick()
            onNodeWithText("Paste a Bilibili video link or enter a BV or AV code.").assertIsDisplayed()
            onNode(hasSetTextAction()).performTextReplacement("BV0000000000")
            onNodeWithText("Watch video").performClick()
            onNodeWithText("Open in Bilibili").assertIsDisplayed()
            onNodeWithContentDescription("Back").performClick()
            onNodeWithText("BV0000000000").assertIsDisplayed()
        }
    }

    @Test fun sharedBilibiliLinkCanStillBeSavedOrOpenedInThePlayer(): Unit = with(compose) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val share = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "【Example】 https://www.bilibili.com/video/BV0000000000/")
        }
        ActivityScenario.launch<MainActivity>(share).use {
            onNodeWithText("Save to ", substring = true).assertIsEnabled()
            onNodeWithText("Watch in Home Centre").performClick()
            waitUntil(10_000) { onAllNodesWithText("Open in Bilibili").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Back").performClick()
            onNodeWithText("Save to ", substring = true).assertIsEnabled()
        }
    }
}
