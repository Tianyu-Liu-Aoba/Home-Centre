package dev.homecentre

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1200dp-h800dp-land-mdpi")
class RecipeChatTest {
    @get:Rule val compose = createComposeRule()
    private val answer = """{"message":"Try this.","recipe":{"name":"Toast","details":"Serves one","ingredients":["1 slice bread"],"steps":["Toast the bread."],"uses":[[0,5]]}}"""

    @Test fun validatesSuggestionsAndKeepsImportsSeparate() {
        val recipe = requireNotNull(recipeAnswer("```json\n$answer\n```").recipe)
        assertEquals(listOf(listOf(0)), recipe.uses)
        val clip = recipe.suggestionClip()
        assertTrue(clip.recipe!!.details.contains("AI suggestion"))
        assertEquals(recipe.steps, importRecipe(clip.body, null).steps)
        assertNull(recipeAnswer("""{"message":"How many people?"}""").recipe)
        assertThrows(ServiceError::class.java) { recipeAnswer(answer.replace("[\"1 slice bread\"]", "[]")) }
        assertThrows(ServiceError::class.java) { recipeAnswer(answer.replace("\"Toast the bread.\"", "null")) }
        assertThrows(ServiceError::class.java) { recipeAnswer("{partial") }
        assertThrows(ServiceError::class.java) { importRecipe("https://example.org", null, allowLink = false) }
    }

    @Test fun sendsRecentPairsInOrderAndNeverSendsPartialTurns() {
        val turns = (1..10).map { ChatTurn("q$it","a$it") }
        val messages = chatMessages("next", turns, RECIPE_PROMPT)
        assertEquals(18, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("q3", messages.getJSONObject(1).getString("content"))
        assertEquals("assistant", messages.getJSONObject(16).getString("role"))
        assertEquals("a10", messages.getJSONObject(16).getString("content"))
        assertEquals("next", messages.getJSONObject(17).getString("content"))
        assertEquals(1, chatMessages("next", turns + ChatTurn("large", "x".repeat(24000))).length())
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, speechIntent("Ask").action)
    }

    @Test fun matchesSavedRecipesLocallyWithoutNotes() {
        val result = recipeAnswer("""{"message":"Try soup","keywords":["tomato","soup"]}""")
        val soup = Recipe("Tomato soup",listOf("4 tomatoes"),listOf("Blend.")).suggestionClip()
        val salad = Recipe("Salad",listOf("2 tomatoes"),listOf("Toss.")).suggestionClip()
        val note = Clip("Tomato soup","Other text")
        assertEquals(listOf(soup,salad), result.savedMatches(listOf(note,salad,soup)))
    }

    @Test fun searchesIndependentSitesAndSkipsUnavailableSources() {
        val results = kotlinx.coroutines.runBlocking {
            searchRecipes("rice & peas", RecipeSite.entries) { url ->
                assertTrue(url.endsWith("rice+%26+peas"))
                when {
                    url.startsWith(RecipeSite.TIN.origin) -> """
                        <main><article><h2 class="entry-title"><a href="https://www.recipetineats.com/rice/">Rice</a></h2>
                        <h2 class="entry-title"><a href="/peas/">Peas</a></h2></article></main>"""
                    url.startsWith(RecipeSite.GOOD.origin) -> """
                        <a href="/recipes/pilaf?ref=search"><h2>Pilaf</h2></a>
                        <a href="https://other.example/recipes/pilaf"><h2>Off site</h2></a>"""
                    else -> throw java.io.IOException()
                }
            }
        }
        assertEquals(listOf("Rice","Pilaf","Peas"), results.map { it.name })
        assertEquals("https://www.bbcgoodfood.com/recipes/pilaf", results[1].link)
    }

    @Test fun refinesBeforeSavingAndStartsFresh(): Unit = with(compose) {
        val h = Hub(RuntimeEnvironment.getApplication())
        val recognizer = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, (input as Intent).action)
                    val result = Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf("Toast"))
                    dispatchResult(requestCode, Activity.RESULT_OK, result)
                }
            }
        }
        var saved: Recipe? = null
        var history = emptyList<ChatTurn>()
        setContent {
            CompositionLocalProvider(LocalHub provides h, LocalActivityResultRegistryOwner provides recognizer) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RecipeConversationContent(ask = { question, previous ->
                        history = previous
                        if (question == "For two") answer.replace("1 slice bread", "2 slices bread") else answer
                    }, save = { saved = it })
                }
            }
        }
        onNodeWithContentDescription("Voice input").assertIsEnabled().performClick()
        onNodeWithText("Toast").assertExists()
        onNodeWithText("Ask a follow-up").assertDoesNotExist()
        onNodeWithText("Send").performClick()
        onNodeWithText("Ask a follow-up").performTextInput("For two")
        onNodeWithText("Send").performClick()
        onNodeWithText("•  2 slices bread").assertExists()
        assertEquals(listOf(ChatTurn("Toast", answer)), history)
        assertNull(saved)
        onNodeWithText("Save and cook").performScrollTo().performClick()
        assertEquals("2 slices bread", saved?.ingredients?.single())
        onNodeWithText("New chat").performScrollTo().performClick()
        onNodeWithText("What would you like to cook?").performTextInput("Another")
        onNodeWithText("Send").performClick()
        waitForIdle()
        assertTrue(history.isEmpty())
    }
}
