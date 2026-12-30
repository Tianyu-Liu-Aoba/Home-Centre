package dev.homecentre

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SharedConnectionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun profile() = Member(UUID.randomUUID().toString(), "Test " + UUID.randomUUID().toString().take(6))
    private val owner = profile()
    private val guest = profile()
    private val third = profile()
    private val agent = Account("https://example.org/chat", "test-agent-key", "test-model")
    private val personal = Account("https://example.org/other", "test-other-key", "other")
    private val home = Account("https://example.org", "test-home-key")

    private fun withProfiles(test: (Hub, Household) -> Unit) {
        val h = ViewModelProvider(compose.activity)[Hub::class.java]
        val original = h.member
        val users = listOf(owner, guest, third)
        try {
            users.forEach(h.storage::save)
            test(h, h.storage)
        } finally {
            compose.runOnIdle {
                h.switchTo(original.id)
                users.filter { it in h.storage.members() }.forEach { h.storage.remove(it.id) }
            }
        }
    }

    @Test fun sharesOnlyPublishedServicesAndFollowsReplacement() = withProfiles { _, store ->
        store.bind(owner, Provider.AGENT, agent)
        store.bind(owner, Provider.HOME, home)
        store.bind(guest, Provider.AGENT, personal)
        assertTrue(runCatching { store.useShared(guest, Provider.AGENT, owner) }.isFailure)
        store.setSharing(owner, Provider.AGENT, true)
        assertEquals(personal, store.account(guest, Provider.AGENT))
        assertFalse(store.connected(third, Provider.AGENT))
        store.useShared(guest, Provider.AGENT, owner)
        assertTrue(runCatching { store.setSharing(guest, Provider.AGENT, true) }.isFailure)
        assertNull(store.account(guest, Provider.HOME))
        assertNull(store.account(guest, Provider.MUSIC))
        store.setSharing(owner, Provider.HOME, true)
        store.useShared(guest, Provider.HOME, owner)
        val updated = agent.copy(token = "replacement-key", model = "new-model")
        store.bind(owner, Provider.AGENT, updated)
        val reopened = Household(compose.activity)
        assertEquals(updated, reopened.account(guest, Provider.AGENT))
        assertEquals(home, reopened.account(guest, Provider.HOME))
        val prefs = compose.activity.getSharedPreferences("household", Context.MODE_PRIVATE)
        assertFalse(prefs.contains("${guest.id}/HOME"))
        assertFalse(prefs.all.values.any { it.toString().contains(updated.token) })
        store.setSharing(owner, Provider.AGENT, false)
        store.setSharing(owner, Provider.AGENT, true)
        assertEquals(personal, store.account(guest, Provider.AGENT))
        store.bind(owner, Provider.HOME, null)
        assertFalse(store.connected(guest, Provider.HOME))
        store.useShared(guest, Provider.AGENT, owner)
        store.useShared(third, Provider.AGENT, owner)
        store.remove(owner.id)
        assertEquals(personal, store.account(guest, Provider.AGENT))
        assertFalse(store.connected(third, Provider.AGENT))
    }

    @Test fun profileCanJoinAndLeaveWithoutRetypingAKey() = withProfiles { h, store ->
        with(compose) {
            runOnIdle {
                store.bind(owner, Provider.AGENT, agent)
                h.switchTo(owner.id)
                h.sheet = Sheet.AGENT
            }
            onNodeWithText("Share with other profiles").performScrollTo().performClick()
            onNodeWithText("Stop sharing").assertExists()
            runOnIdle {
                h.switchTo(guest.id)
                h.sheet = Sheet.AGENT
                h.prompt = "Unsent question"
            }
            onNodeWithText("Use ${owner.name}’s connection").performScrollTo().performClick()
            runOnIdle {
                assertEquals(agent, store.account(guest, Provider.AGENT))
                assertTrue(h.prompt.isEmpty())
                h.sheet = Sheet.AGENT
            }
            onNodeWithText("API key (optional)").assertDoesNotExist()
            onNodeWithText("Stop using shared connection").performScrollTo().performClick()
            runOnIdle {
                assertFalse(store.connected(guest, Provider.AGENT))
                assertEquals(agent, store.account(owner, Provider.AGENT))
            }
        }
    }
}
