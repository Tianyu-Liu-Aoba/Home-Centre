package dev.homecentre

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class RecipeNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun cookingScalesEveryStepAndStartsSelectedTimers(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val recipe = Recipe("Carrot soup", listOf("400 g carrots","500 ml water","2 tsp salt"),
            listOf("Chop 400 g carrots.", "Simmer the carrots with 500 ml water for 8–10 minutes. Let stand for 3–5 minutes.",
                "Stir in 2 tsp salt."),
            "Serves 4")
        lateinit var originalTimers: TimerBoard
        try {
            runOnIdle {
                originalTimers = h.timers
                h.selection = Clip(recipe.name,"",recipe = recipe)
                h.sheet = Sheet.COOK
            }
            onNodeWithTag("cooking").assertIsDisplayed()
            onNodeWithTag("ingredient-0").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Unchecked, Used this step and next step"))
            onNodeWithTag("ingredient-1").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Unchecked, Used next step"))
            onNodeWithTag("ingredient-0").performClick()
            onNodeWithText("Portions").performClick()
            onNodeWithText("Available ingredient").performClick()
            onNodeWithText("Amount on hand").performTextReplacement("200")
            onNodeWithText("Apply").performClick()
            onNodeWithText("Serves 2").assertIsDisplayed()
            onNodeWithText("200 g carrots").assertIsDisplayed()
            onNodeWithText("Chop 200 g carrots.").assertIsDisplayed()
            onNodeWithTag("ingredient-0").assertIsOn()
            onNodeWithText("Next").performClick()
            onNodeWithText("Simmer the carrots with 250 ml water for 8–10 minutes. Let stand for 3–5 minutes.").assertIsDisplayed()
            onNodeWithTag("ingredient-2").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Unchecked, Used next step"))
            val back = onNodeWithText("Back").fetchSemanticsNode().boundsInRoot
            val next = onNodeWithText("Next").fetchSemanticsNode().boundsInRoot
            check(kotlin.math.abs(back.width - next.width) <= 1f && back.height == next.height)
            val timers = onNodeWithTag("recipe-timers")
            check(timers.fetchSemanticsNode().boundsInRoot.height >= next.height * .85f)
            timers.performClick()
            val first = onNodeWithText("Start · Simmer · 8–10 minutes",useUnmergedTree = true)
            val firstHint = onNodeWithText("First check at 08:00",useUnmergedTree = true)
            val second = onNodeWithText("Start · Stand · 3–5 minutes",useUnmergedTree = true)
            val secondHint = onNodeWithText("First check at 03:00",useUnmergedTree = true)
            val rows = listOf(first, firstHint, second, secondHint).map { it.fetchSemanticsNode().boundsInRoot }
            check(rows.zipWithNext().all { (a,b) -> a.bottom < b.top }) { "Timer labels overlap: $rows" }
            onNodeWithText("Start · Simmer · 8–10 minutes").performClick()
            runOnIdle {
                check(h.timers.entries.last().countdown.duration == 480000L)
                check(h.timers.entries.size == originalTimers.entries.size + 1)
            }
            timers.performClick()
            onNodeWithText("Pause · Simmer · 8–10 minutes").performClick()
            runOnIdle { check(h.timers.entries.last().countdown.end == 0L) }
            timers.performClick()
            onNodeWithText("Resume · Simmer · 8–10 minutes").performClick()
            runOnIdle { check(h.timers.entries.last().countdown.running(h.now)) }
            onNodeWithText("Next").performClick()
            onNodeWithText("Stir in 1 tsp salt.").assertIsDisplayed()
            onNodeWithContentDescription("Close cooking view").performClick()
            onNodeWithTag("cooking").assertDoesNotExist()
            runOnIdle { check(h.timers.entries.last().countdown.running(h.now)) }
        } finally {
            runOnIdle {
                h.clock.set(originalTimers)
                h.timers = originalTimers
                h.sheet = null
                h.selection = null
            }
        }
    }

    @Test fun topLeftCloseEndsCookingFromTheExpandedTile(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val user = Member(UUID.randomUUID().toString(),"Cooking exit")
        val recipe = Recipe("Lentil soup", listOf("200 g lentils"), listOf("Rinse the lentils.", "Simmer for 20 minutes."))
        try {
            runOnIdle {
                h.storage.save(user)
                h.switchTo(user.id)
                h.layout = h.layout.withTile(TileId.RECIPES,true)
                h.storeClips(listOf(Clip(recipe.name,"Lentil soup",recipe = recipe)))
                h.storage.value(user,"wall",FocusLayout(h.layout.order,listOf(TileId.RECIPES)).encode())
                h.useFocusMode(true)
            }
            onNodeWithContentDescription("Cook Lentil soup").performClick()
            onNodeWithContentDescription("Close cooking view").assertIsDisplayed()
            val expand = onNodeWithContentDescription("Open Recipes full screen")
            val exitFullScreen = onNodeWithContentDescription("Exit full screen")
            expand.performClick()
            onNodeWithText("Next").performClick()
            exitFullScreen.performClick()
            onNodeWithTag("fullscreen-RECIPES").assertDoesNotExist()
            onNodeWithTag("recipe-step").assertTextEquals("Step 2 of 2")
            expand.performClick()
            onNodeWithTag("recipe-step").assertTextEquals("Step 2 of 2")
            onNodeWithTag("fullscreen-RECIPES").assertIsDisplayed()
            val close = onNodeWithContentDescription("Close cooking view").fetchSemanticsNode().boundsInRoot
            val collapse = exitFullScreen.fetchSemanticsNode().boundsInRoot
            check(close.right < collapse.left)
            onNodeWithContentDescription("Close cooking view").performClick()
            onNodeWithTag("fullscreen-RECIPES").assertDoesNotExist()
            onNodeWithTag("cooking").assertDoesNotExist()
            onNodeWithContentDescription("Cook Lentil soup").performClick()
            onNodeWithContentDescription("Close cooking view").performClick()
            onNodeWithTag("cooking").assertDoesNotExist()
        } finally {
            runOnIdle { h.switchTo(original); h.storage.remove(user.id) }
        }
    }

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

    @Test fun searchKeepsChatDraftAndOpensFileImporter(): Unit = with(compose) {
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
            onNodeWithText("Choose files").assertIsDisplayed()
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

    @Test fun recipesAndTimerCanBeFocusedIndependently(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member.id
        val timers = h.timers
        val user = Member(UUID.randomUUID().toString(),"Standalone tiles")
        try {
            runOnIdle {
                h.storage.save(user)
                h.switchTo(user.id)
                val recipe = importRecipe("Herb Soup\nIngredients\n1 onion\nMethod\nChop the onion.",null,false)
                h.storeClips(listOf(Clip("Herb Soup","",recipe = recipe),Clip("Shopping list","Apples")))
                h.timers = TimerBoard(285000)
                h.useFocusMode(true)
            }
            onNodeWithContentDescription("Add tile").performClick()
            onNodeWithText("Recipes").performClick()
            onNodeWithContentDescription("Focus Recipes").performTouchInput { doubleClick() }
            waitUntil(5000) { onNodeWithTag("focused-RECIPES").isDisplayed() }
            onNodeWithContentDescription("Add tile").performClick()
            onNodeWithText("Timer").performClick()
            onNodeWithContentDescription("Focus Timer").performTouchInput { click() }
            waitUntil(5000) { onNodeWithTag("focused-TIMER").isDisplayed() }
            val recipes = hasAnyAncestor(hasTestTag("focused-RECIPES"))
            onNode(recipes and hasText("Herb Soup"),useUnmergedTree = true).assertIsDisplayed()
            onNode(recipes and hasText("Shopping list"),useUnmergedTree = true).assertDoesNotExist()
            onNodeWithText("Import recipe").performClick()
            onNodeWithText("Choose files").assertIsDisplayed()
            val withinTimer = hasAnyAncestor(hasTestTag("focused-TIMER"))
            onNode(withinTimer and hasText("04:45"),useUnmergedTree = true).assertIsDisplayed()
            onNode(withinTimer and hasText("Set time")).performClick()
            onNodeWithTag("card-TIMER").assertIsDisplayed()
            onNodeWithTag("card-RECIPE").assertIsDisplayed()
        } finally {
            runOnIdle { h.timers = timers; h.switchTo(original); h.storage.remove(user.id) }
        }
    }
}
