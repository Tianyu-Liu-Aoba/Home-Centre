package dev.homecentre

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1200dp-h800dp-land-mdpi")
class AgentPresetTest {
    @get:Rule val compose = createComposeRule()
    private var saved: Account? = null

    private fun show(provider: Provider = Provider.AGENT) {
        compose.setContent {
            Column { ConnectionForm(provider, linked = true) { saved = it } }
        }
    }

    private fun select(label: String) = with(compose) {
        onNodeWithText("Provider").performClick()
        onNodeWithText(label).performClick()
    }

    @Test fun presetsFillTheModelAndRequireAFreshKey(): Unit = with(compose) {
        show()
        val hosts = mapOf(
            "OpenAI" to "api.openai.com/v1",
            "Claude (Anthropic)" to "api.anthropic.com/v1",
            "Gemini (Google)" to "generativelanguage.googleapis.com/v1beta/openai",
            "DeepSeek" to "api.deepseek.com",
            "Mistral" to "api.mistral.ai/v1",
            "Groq" to "api.groq.com/openai/v1"
        )
        for ((label, path) in hosts) {
            select(label)
            onNodeWithText("Chat endpoint").assertDoesNotExist()
            onNodeWithText("Save").assertIsNotEnabled()
            onNodeWithText("API key").performTextInput("test-key")
            onNodeWithText("Save").assertIsEnabled().performClick()
            assertEquals("https://$path/chat/completions", saved?.endpoint)
            assertEquals("test-key", saved?.token)
            assertFalse(saved?.model.isNullOrBlank())
        }
        onNodeWithText("Model").performTextReplacement("  another-model  ")
        onNodeWithText("Save").performClick()
        assertEquals("another-model", saved?.model)
        onNodeWithText("Disconnect").performClick()
        assertNull(saved)
    }

    @Test fun customStillAcceptsKeylessHttpsAndDoesNotInheritCredentials(): Unit = with(compose) {
        show()
        select("OpenAI")
        onNodeWithText("API key").performTextInput("private-key")
        select("Custom")
        onNodeWithText("Chat endpoint").performTextInput("http://example.org/chat")
        onNodeWithText("Model").performTextInput("local")
        onNodeWithText("Save").assertIsNotEnabled()
        onNodeWithText("Chat endpoint").performTextReplacement("https://example.org/chat")
        onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(Account("https://example.org/chat", "", "local"), saved)
    }

    @Test fun homeAssistantStillRequiresAnAccessToken(): Unit = with(compose) {
        show(Provider.HOME)
        onNodeWithText("Provider").assertDoesNotExist()
        onNodeWithText("Server URL").performTextInput("https://home.example.org")
        onNodeWithText("Save").assertIsNotEnabled()
        onNodeWithText("Access token").performTextInput("home-key")
        onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(Account("https://home.example.org", "home-key"), saved)
    }
}
