package dev.homecentre

import android.app.NotificationManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class StockFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun profilesCanEditOneListAndRestoreTheirOwnOnRevocation(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member
        val owner = Member(UUID.randomUUID().toString(),"Stock owner")
        val borrower = Member(UUID.randomUUID().toString(),"Stock borrower")
        val plugin = activity.assets.open("plugins/homecentre.stock.json").bufferedReader().use {
            PluginFormat.parse(it.readText())
        }
        fun ownList(member: Member, name: String) {
            h.storage.save(member)
            h.switchTo(member.id)
            h.layout = h.plugins.install(plugin,h.layout,true)
            h.plugins.stock(plugin).save(Supply(name,4,0,alerts = false))
        }
        try {
            runOnIdle {
                ownList(borrower,"Private supplies")
                ownList(owner,"Shared supplies")
                h.sheet = Sheet.PEOPLE
            }
            onNodeWithText("Shared features").performClick()
            onNode(isToggleable()).performClick()
            runOnIdle {
                check(h.storage.offersStock(owner,plugin.id))
                h.switchTo(borrower.id)
                h.sheet = Sheet.SHARING
            }
            onNodeWithText("Use shared list").performScrollTo().performClick()
            onNodeWithText("Shared by Stock owner",substring = true).assertExists()
            runOnIdle {
                check(h.plugins.stock(plugin).owner == owner)
                h.openStock(plugin)
            }
            onNodeWithContentDescription("Decrease Shared supplies").performScrollTo().performClick()
            runOnIdle {
                h.switchTo(owner.id)
                check(h.plugins.stock(plugin).items.single().count == 3)
                h.sheet = Sheet.SHARING
            }
            onNode(isToggleable()).performClick()
            runOnIdle {
                h.switchTo(borrower.id)
                val privateBook = h.plugins.stock(plugin)
                check(privateBook.owner == borrower && privateBook.items.single().name == "Private supplies")
                check(PluginLibrary(h.storage,owner).stock(plugin).items.single().count == 3)
            }
        } finally {
            runOnIdle {
                h.switchTo(original.id)
                h.storage.remove(owner.id)
                h.storage.remove(borrower.id)
            }
        }
    }

    @Test fun installTrackRestockAndRemove(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val member = Member(UUID.randomUUID().toString(),"Stock test")
        val manager = activity.getSystemService(NotificationManager::class.java)
        fun alerts() = manager.activeNotifications.filter { it.tag?.startsWith("stock/${member.id}/") == true }
        try {
            runOnIdle { h.storage.save(member); h.switchTo(member.id) }
            onNodeWithContentDescription("Control centre").performClick()
            onNodeWithText("Plugin marketplace").performScrollTo().performClick()
            onAllNodesWithText("Preview & install")[0].performScrollTo().performClick()
            onNodeWithText("Install").performScrollTo().performClick()
            onNodeWithText("Add item").performClick()
            onNodeWithTag("supplyName").performTextInput("Kitchen rolls")
            onNodeWithTag("supplyCount").performTextInput("4")
            onNodeWithTag("supplyLimit").performTextReplacement("3")
            onNodeWithText("Save item").performScrollTo().performClick()
            onNodeWithText("All stocked up").assertExists()
            val book = h.plugins.stock(h.plugins.installed.single())
            runOnIdle { check(book.items.single().run { count == 4 && threshold == 3 }) { book.items.toString() } }
            onNodeWithText("Home").performClick()
            onNodeWithContentDescription("Edit Household stock").performScrollTo()
            onNodeWithContentDescription("Decrease Kitchen rolls").assertIsDisplayed().performClick()
            runOnIdle { check(book.items.single().count == 3) { book.items.toString() } }
            onNodeWithText("Running low").assertExists()
            onNodeWithText("1 low",useUnmergedTree = true).assertExists()
            val enabled = h.plugins.stock(h.plugins.installed.single()).notificationsEnabled()
            if (enabled) {
                waitUntil(5000) { alerts().size == 1 }
                alerts().single().notification.contentIntent.send()
                waitUntil(5000) { h.tab == Tab.STOCK }
            } else onNodeWithContentDescription("Manage stock").performScrollTo().performClick()
            if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("preview") == "true") {
                val extras = listOf(Supply("Bin bags",12,4), Supply("Dishwasher tablets",18,5), Supply("Hand soap",4,1))
                runOnIdle { extras.forEach(book::save) }
                waitForIdle()
                val ui = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
                android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("screencap -p /data/local/tmp/hc-stock.png")).use { it.readBytes() }
                runOnIdle { extras.forEach(book::remove) }
            }
            onNodeWithText("Low stock (1)").performScrollTo().performClick()
            onNodeWithContentDescription("Increase Kitchen rolls").performScrollTo().performClick()
            onNodeWithText("Nothing to restock").assertExists()
            waitUntil(5000) { alerts().isEmpty() }
            onNodeWithText("All (1)").performClick()
            onNodeWithContentDescription("Edit Kitchen rolls").performScrollTo().performClick()
            onNodeWithText("Remove item").performScrollTo().performClick()
            onNodeWithText("Remove").performClick()
            onNodeWithText("Start your list").assertExists()
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(member.id) }
        }
    }
}
