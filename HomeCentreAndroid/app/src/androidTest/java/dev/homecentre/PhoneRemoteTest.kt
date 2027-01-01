package dev.homecentre

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

class PhoneRemoteTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun sameLinkWorksAfterRecreationAndClosesInBackground(): Unit = with(compose) {
        val hub = ViewModelProvider(activity)[Hub::class.java]
        runOnIdle { hub.sheet = Sheet.PAIR }
        onNodeWithText("Start 10-minute session").performClick()
        waitUntil(5_000) { hub.pairing != null }
        val link = runOnIdle { URI(requireNotNull(hub.pairing)) }
        assertEquals("HTTP/1.1 200 OK", request(link))

        activityRule.scenario.recreate()

        onNodeWithContentDescription("Scan to open the phone remote").assertIsDisplayed()
        runOnIdle { assertEquals(link.toString(), hub.pairing) }
        assertEquals("HTTP/1.1 200 OK", request(link))
        assertEquals("HTTP/1.1 200 OK", request(link, "Remote test note"))
        runOnIdle { assertEquals("Remote test note", hub.selection?.body) }

        activityRule.scenario.moveToState(Lifecycle.State.CREATED)

        activityRule.scenario.onActivity { assertNull(hub.pairing) }
        assertThrows(ConnectException::class.java) { request(link) }
        activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun request(link: URI, note: String? = null): String {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(link.host, link.port), 4_000)
            socket.soTimeout = 4_000
            val headers = if (note == null) {
                "GET / HTTP/1.1\r\nHost: ${link.authority}\r\n"
            } else {
                "POST /send HTTP/1.1\r\nHost: ${link.authority}\r\nOrigin: http://${link.authority}\r\n" +
                    "X-Pair: ${link.fragment}\r\nContent-Length: ${note.toByteArray().size}\r\n"
            }
            socket.getOutputStream().write((headers + "\r\n" + note.orEmpty()).toByteArray())
            return socket.getInputStream().bufferedReader().readLine()
        }
    }
}
