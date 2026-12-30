package dev.homecentre

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class MarketplaceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun createUseUpdateAndUninstall(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Marketplace test")
        try {
            runOnIdle { h.storage.save(member); h.switchTo(member.id) }
            onNodeWithContentDescription("Control centre").performClick()
            onNodeWithText("Plugin marketplace").performScrollTo().performClick()
            onNodeWithText("Create plugin").performClick()
            onNodeWithText("Preview").performScrollTo().performClick()
            onNodeWithContentDescription("Increase Books read").performClick()
            onNodeWithText("Install").performScrollTo().performClick()
            onNodeWithText("Installed (1)").assertExists()
            onNodeWithText("Home").performClick()
            onNodeWithContentDescription("Edit Reading goals").performScrollTo()
            onNodeWithText("0 / 12").assertIsDisplayed()
            onNodeWithContentDescription("Increase Books read").performClick()
            onNodeWithText("1 / 12").assertExists()
            runOnIdle {
                h.switchTo(original)
                h.switchTo(member.id)
            }
            onNodeWithContentDescription("Edit Reading goals").performScrollTo()
            onNodeWithText("1 / 12").assertIsDisplayed()
            onNodeWithContentDescription("Manage plugins").performScrollTo().performClick()
            onNodeWithText("Installed (1)").performClick()
            onNodeWithContentDescription("Edit Reading goals").performScrollTo().performClick()
            val p = h.plugins.installed.single()
            onNode(hasSetTextAction()).performTextReplacement(p.source.replace("\"version\": 1","\"version\": 2"))
            onNodeWithText("Preview").performScrollTo().performClick()
            onNodeWithText("Update").performScrollTo().performClick()
            runOnIdle {
                val updated = h.plugins.installed.single()
                check(updated.version == 2 && h.plugins.value(updated, updated.blocks.first()) == 1)
            }
            onNodeWithContentDescription("Uninstall Reading goals").performScrollTo().performClick()
            onNodeWithText("Uninstall").performClick()
            onNodeWithText("No plugins installed").assertExists()
            runOnIdle { check(h.layout == CardLayout()) }
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }
}
