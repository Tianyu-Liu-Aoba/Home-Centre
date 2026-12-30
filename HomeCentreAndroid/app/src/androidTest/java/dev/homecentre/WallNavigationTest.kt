package dev.homecentre

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WallNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun returningFromBothSidesKeepsWallCentred(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(java.util.UUID.randomUUID().toString(), "Wall navigation")
        try {
            runOnIdle {
                h.storage.save(member)
                h.switchTo(member.id)
                h.useFocusMode(true)
            }
            val media = onNodeWithTag("focused-MEDIA")
            val left = onNodeWithContentDescription("Return to grid")
            val right = onNodeWithContentDescription("Wall menu")
            val start = media.fetchSemanticsNode().boundsInRoot.center
            val leftX = left.fetchSemanticsNode().boundsInRoot.center.x
            val rightX = right.fetchSemanticsNode().boundsInRoot.center.x
            assertEquals(onRoot().fetchSemanticsNode().boundsInRoot.center.x, start.x, 2f)
            for ((step, side) in listOf("Smart devices", "Apps", "Smart devices", "Apps").withIndex()) {
                onNodeWithContentDescription(side).performClick()
                onNodeWithContentDescription("Widgets").assertIsDisplayed()
                when (step) {
                    0 -> onNodeWithContentDescription("Widgets").performClick()
                    1 -> runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
                    2 -> onRoot().performTouchInput { swipeLeft() }
                    else -> onRoot().performTouchInput { swipeRight() }
                }
                waitUntil(5000) { left.isDisplayed() }
                waitForIdle()
                val now = media.fetchSemanticsNode().boundsInRoot.center
                assertEquals(side, start.x, now.x, 2f)
                assertEquals(side, start.y, now.y, 2f)
                assertEquals(side, leftX, left.fetchSemanticsNode().boundsInRoot.center.x, 2f)
                assertEquals(side, rightX, right.fetchSemanticsNode().boundsInRoot.center.x, 2f)
            }
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }
}
