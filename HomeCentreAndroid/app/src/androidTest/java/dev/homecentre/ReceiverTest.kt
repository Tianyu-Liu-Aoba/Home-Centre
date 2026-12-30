package dev.homecentre

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.net.InetSocketAddress
import java.net.Socket
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Exercise real JNI startup and shutdown on an isolated test tablet. */
class ReceiverTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun bothReceiversSurviveLeavingDashboard() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val original = Casting.enabled(ctx)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { Casting.set(it, true) }
                compose.waitUntil(15000) {
                    Casting.air.value?.air?.advertised?.value != null && Casting.cast.value?.ready?.value == true
                }
                compose.onNodeWithText("AirPlay").performClick()
                compose.onNodeWithText("AirPlay password").assertDoesNotExist()
                compose.onNodeWithText("without a password", substring = true).assertIsDisplayed()
                scenario.onActivity { androidx.lifecycle.ViewModelProvider(it)[Hub::class.java].sheet = null }
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                val air = requireNotNull(Casting.air.value)
                assertTrue(air.ready.value)
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", 8009), 1000) }
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                assertTrue(air === Casting.air.value)
            } finally {
                Casting.set(ctx, original)
                if (!original) compose.waitUntil(5000) { Casting.air.value == null && Casting.cast.value == null }
            }
        }
    }

    @Test fun advertiseAirPlay() = receive(true)

    @Test fun airPlayAnswersRtspAndCloses() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val port = AirPlayReceiver(context).use { receiver ->
            val port = receiver.start("Home Centre Test")
            Socket().use {
                it.connect(InetSocketAddress("127.0.0.1", port), 1000)
                it.soTimeout = 4000
                it.getOutputStream().write("OPTIONS * RTSP/1.0\r\nCSeq: 1\r\n\r\n".toByteArray())
                val status = it.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue(status, status.startsWith("RTSP/1.0 200"))
            }
            port
        }
        assertTrue(runCatching { Socket("127.0.0.1", port).close() }.isFailure)
    }
    @Test fun castCanRestart() {
        repeat(2) { receive(false) }
    }

    private fun receive(apple: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, ReceiverActivity::class.java)
            .putExtra("airplay", apple).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<ReceiverActivity>(intent).use {
            compose.waitUntil(12000) {
                compose.onAllNodesWithText("Home Centre", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            if (apple) compose.onNodeWithText("No password required", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Stop receiving").assertIsDisplayed().performClick()
        }
        if (!apple) compose.waitUntil(5000) {
            runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", 8009), 150) }
            }.isFailure
        }
    }
}
