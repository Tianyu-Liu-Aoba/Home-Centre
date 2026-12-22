package dev.homecentre

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ProfileFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun switchAndSave() = with(compose) {
        val store = Household(activity)
        val original = store.active()
        val before = store.clips(original)
        val name = "Test" + System.currentTimeMillis().toString().takeLast(7)
        try {
            waitUntil(8000) {
                onAllNodesWithText(original.name, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText(original.name, useUnmergedTree = true).performClick()
            onNodeWithText("New profile name").performTextInput(name)
            onNodeWithText("Create & switch").performClick()
            onNodeWithText(name, useUnmergedTree = true).assertExists()
            val second = store.active()
            assertEquals(name, second.name)
            val binding = Account("https://example.org", "local-test", "agent")
            store.bind(second, Provider.AGENT, binding)
            assertEquals(binding, store.account(second, Provider.AGENT))
            assertNull(store.account(second, Provider.HOME))
            onNodeWithText("Saved").performClick()
            onNodeWithText("Add item").performClick()
            onNodeWithText("Recipe, note or link").performTextInput("Toast and jam")
            onNodeWithText("Save to $name").performScrollTo().performClick()
            onAllNodesWithText("Toast and jam").onFirst().assertExists()
            onNodeWithText(name, useUnmergedTree = true).performClick()
            onNodeWithText(original.name, useUnmergedTree = true).performClick()
            onNodeWithText("Saved").performClick()
            onNodeWithText("Toast and jam").assertDoesNotExist()
            assertEquals(original, store.active())
            assertEquals(before, store.clips(original))
            assertEquals("Toast and jam", store.clips(second).single().body)
        } finally {
            store.select(original.id)
            store.members().find { it.name == name }?.let { store.remove(it.id) }
        }
    }
}


