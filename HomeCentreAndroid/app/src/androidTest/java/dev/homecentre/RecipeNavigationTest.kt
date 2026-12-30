package dev.homecentre

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class RecipeNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun keyboardKeepsTheActiveCardReadable(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val user = Member(UUID.randomUUID().toString(),"Keyboard test")
        val saved = onNodeWithTag("focused-SAVED")
        val field = onNodeWithText("Dish or ingredients")
        try {
            runOnIdle {
                h.storage.save(user)
                h.switchTo(user.id)
                h.layout = h.layout.withTile(TileId.SAVED,true).withTile(TileId.TIMER,true)
                val wall = FocusLayout(h.layout.order,listOf(TileId.SAVED,TileId.TIMER,TileId.CLOCK,TileId.MEDIA))
                h.storage.value(user,"wall",wall.encode())
                h.useFocusMode(true)
            }
            onNodeWithText("Find recipes").performClick()
            onNodeWithText("Search sites").performClick()
            val before = saved.fetchSemanticsNode().boundsInRoot
            field.performTouchInput { click() }
            field.performTextInput("rice and tomatoes")
            waitUntil(10000) {
                runOnUiThread {
                    androidx.core.view.ViewCompat.getRootWindowInsets(activity.window.decorView)
                        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
                }
            }
            waitForIdle()
            val registry = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("preview") == "true") {
                android.os.SystemClock.sleep(750)
                android.os.ParcelFileDescriptor.AutoCloseInputStream(registry.uiAutomation
                    .executeShellCommand("screencap -p /data/local/tmp/hc-typing.png")).use { it.readBytes() }
            }
            val typing = saved.fetchSemanticsNode().boundsInRoot
            check(typing.width > before.width && typing.height >= before.height) { "Original $before, typing $typing" }
            field.assertIsDisplayed().assertIsFocused()
            onNodeWithContentDescription("Hide keyboard").performClick()
            waitUntil(10000) { saved.fetchSemanticsNode().boundsInRoot == before }
            onNodeWithText("rice and tomatoes").assertIsDisplayed()
            onNodeWithTag("focused-TIMER").assertIsDisplayed()
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(user.id) }
        }
    }

    @Test fun searchKeepsChatDraftAndOpensPdfImporter(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val user = Member(UUID.randomUUID().toString(), "Recipe test")
        try {
            runOnIdle {
                h.storage.save(user)
                h.storage.bind(user, Provider.AGENT, Account("https://example.org", "", "test"))
                h.switchTo(user.id)
                h.tab = Tab.SAVED
            }
            onNodeWithText("Find recipes").performClick()
            onNodeWithContentDescription("Voice input").assertIsEnabled()
            onNodeWithText("What would you like to cook?").performTextInput("A mushroom dinner")
            onNodeWithText("Search sites").performClick()
            onNodeWithText("All sites").assertIsSelected()
            onNodeWithText("RecipeTin Eats").performScrollTo().performClick().assertIsSelected()
            onNodeWithText("Good Food").assertExists()
            onNodeWithText("BBC Food").assertExists()
            onNodeWithText("Ask agent").performScrollTo().performClick()
            onNodeWithText("A mushroom dinner").assertExists()
            onNodeWithText("Search sites").performClick()
            onNodeWithText("Import a recipe").performScrollTo().performClick()
            onNodeWithText("Choose PDF").assertIsDisplayed()
            onNodeWithText("Photos").assertIsDisplayed()
            onNodeWithText("HTML").assertIsDisplayed()
            onNodeWithText("MHT").assertIsDisplayed()
            onNodeWithText("Save and cook").assertIsNotEnabled()
            onNodeWithText("HTTPS recipe link or recipe text").performTextInput(
                """  <article><h1>番茄汤</h1><h2>用料</h2><ul><li>番茄两个</li></ul>
                <h2>做法</h2><ol><li>番茄切块。</li></ol></article>""")
            waitUntil(5000) { onNodeWithText("Recipe text from HTML").isDisplayed() }
            onNodeWithText("Save and cook").performScrollTo().performClick()
            waitUntil(5000) { onNodeWithTag("cooking").isDisplayed() }
            runOnIdle {
                val recipe = requireNotNull(h.storage.clips(user).single().recipe)
                check(recipe.name == "番茄汤" && recipe.steps == listOf("番茄切块。"))
            }
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(user.id) }
        }
    }
}
