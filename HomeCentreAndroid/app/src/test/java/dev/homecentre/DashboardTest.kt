package dev.homecentre

import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1200dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun sampleCover(): ByteArray {
        val bitmap = Bitmap.createBitmap(1280, 1280, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xff254a97.toInt())
        canvas.drawCircle(354f, 857f, 530f, android.graphics.Paint().apply { color = 0xffee633d.toInt() })
        return java.io.ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            it.toByteArray()
        }
    }

    @Test fun airPlayTrackChangesAndDisconnect(): Unit = with(compose) {
        val receiver = AirPlayReceiver(activity.applicationContext)
        val previous = Casting.air.value
        try {
            runOnIdle {
                Casting.air.value = Session(receiver, null, null)
                receiver.onConnectionInit()
                receiver.onMetadata(dmap("mlit", dmap("minm", "Night Train") + dmap("asar", "星空")))
                receiver.onProgress(0, 44_100L * 74, 44_100L * 203)
                receiver.audioActive.value = true
            }
            onNodeWithText("Night Train").assertIsDisplayed()
            onNodeWithText("星空").assertIsDisplayed()
            onNodeWithText("Now receiving").assertDoesNotExist()
            onNodeWithContentDescription("Playback settings").assertIsDisplayed()
            onNodeWithTag("media-timeline").assertIsDisplayed()
            onNodeWithText("1:14").assertIsDisplayed()
            onNodeWithText("3:23").assertIsDisplayed()
            onNodeWithText("AirPlay").assertDoesNotExist()
            onNodeWithText("Google Cast").assertDoesNotExist()
            onNodeWithContentDescription("Previous").assertIsNotEnabled()
            onNodeWithContentDescription("Next").assertIsNotEnabled()
            receiver.onCoverArt(sampleCover())
            waitUntil(5000) { receiver.cover.value != null }
            assertTrue(requireNotNull(receiver.cover.value).width <= 1024)
            onNodeWithContentDescription("AirPlay album artwork").assertIsDisplayed()
            runOnIdle {
                val view = activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File("build/air-art.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            val h = androidx.lifecycle.ViewModelProvider(activity)[Hub::class.java]
            runOnIdle {
                receiver.remote.available.value = true
                receiver.clock.packet(android.os.SystemClock.elapsedRealtime())
                h.storage.value(h.member, "wall", "CLOCK,MEDIA|MEDIA")
                h.useFocusMode(true)
            }
            onNodeWithTag("focused-MEDIA").assertIsDisplayed()
            onNodeWithContentDescription("Previous").assertIsEnabled()
            onNodeWithContentDescription("Next").assertIsEnabled()
            onNodeWithTag("media-timeline").assertIsDisplayed()
            onNodeWithContentDescription("Seek").assertDoesNotExist()
            runOnIdle {
                val view = activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File("build/air-focus.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            onNodeWithContentDescription("Open Media full screen").performClick()
            onNodeWithTag("fullscreen-MEDIA").assertIsDisplayed()
            onNodeWithContentDescription("Album art").assertIsDisplayed()
            onNodeWithTag("media-timeline").assertIsDisplayed()
            onNodeWithContentDescription("Exit full screen").performClick()
            onNodeWithContentDescription("Actions for Media").performClick()
            onNodeWithText("Playback settings").performClick()
            onNodeWithText("Receive AirPlay").assertExists()
            onNodeWithText("Receive Google Cast").assertExists()
            onNodeWithTag("card-MUSIC").assertIsDisplayed()
            runOnIdle { check(h.sheet == null && h.tab == Tab.HOME) }
            onNodeWithContentDescription("Actions for Media").performClick()
            onNodeWithText("Back in Media").performClick()
            onNodeWithTag("card-MUSIC").assertDoesNotExist()
            runOnIdle { h.useFocusMode(false) }
            runOnIdle {
                h.storage.value(h.member, "wall", "CLOCK,MEDIA|CLOCK")
                h.useFocusMode(true)
            }
            onNodeWithTag("summary-MEDIA", useUnmergedTree = true).assertTextEquals("Night Train")
            runOnIdle { h.useFocusMode(false) }
            runOnIdle { receiver.onMetadata(dmap("minm", "Second track")) }
            onNodeWithText("Second track").assertIsDisplayed()
            onNodeWithText("星空").assertDoesNotExist()
            onNodeWithText("Receiving in the background").assertDoesNotExist()
            onNodeWithContentDescription("AirPlay album artwork").assertDoesNotExist()
            runOnIdle { receiver.onConnectionDestroy() }
            onNodeWithText("Second track").assertDoesNotExist()
            assertNull(receiver.track.value)
        } finally {
            runOnIdle { Casting.air.value = previous; receiver.close() }
        }
    }

    @Test fun airPlayFullScreenShowsSong(): Unit = with(compose) {
        val receiver = AirPlayReceiver(activity.applicationContext)
        val previous = Casting.air.value
        try {
            receiver.advertised.value = "Home Centre"
            receiver.audioActive.value = true
            receiver.onCoverArt(sampleCover())
            receiver.onMetadata(dmap("mlit", dmap("minm", "Ocean Path") + dmap("asar", "Blue Birds")))
            waitUntil(5000) { receiver.cover.value != null }
            Casting.air.value = Session(receiver, null, null)
            val intent = Intent(activity, ReceiverActivity::class.java)
                .putExtra("airplay", true).putExtra("shared", true)
            androidx.test.core.app.ActivityScenario.launch<ReceiverActivity>(intent).use {
                onNodeWithText("Minimise").assertIsDisplayed()
                onAllNodesWithText("Ocean Path").onLast().assertIsDisplayed()
                onAllNodesWithText("Blue Birds").onLast().assertIsDisplayed()
                onAllNodesWithContentDescription("AirPlay album artwork").onLast().assertIsDisplayed()
                runOnIdle { receiver.onMetadata(byteArrayOf()) }
                assertNull(receiver.cover.value)
                onNodeWithText("Playing audio · No track details from sender").assertIsDisplayed()
            }
        } finally {
            runOnIdle { Casting.air.value = previous; receiver.close() }
        }
    }

    @Test fun dlnaUsesSeparateReceiver(): Unit = with(compose) {
        onNodeWithText("DLNA").assertDoesNotExist()
        onNodeWithText("Google Cast").performClick()
        onNodeWithText("Get LeanCast for DLNA").assertExists()
        onNodeWithContentDescription("Close").performClick()

        val component = ComponentName(LEANCAST, "io.leancast.app.MainActivity")
        val pm = shadowOf(activity.packageManager)
        pm.addActivityIfNotPresent(component).exported = true
        pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        })
        activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        onNodeWithText("DLNA").assertIsDisplayed().performClick()
        runOnIdle { assertEquals(component, shadowOf(activity).nextStartedActivity.component) }
    }

    @Test fun tabletDashboard(): Unit = with(compose) {
        onNodeWithText("AirPlay").assertIsDisplayed()
        onNodeWithText("Google Cast").assertIsDisplayed()
        onNodeWithContentDescription("Control centre").assertIsDisplayed()
        onNodeWithContentDescription("Manage calendars").assertIsDisplayed()
        runOnIdle {
            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/tablet.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun sunsetTimer(): Unit = with(compose) {
        val h = androidx.lifecycle.ViewModelProvider(activity)[Hub::class.java]
        runOnIdle {
            h.wallpaper = "ember"
            h.accent = 0
            h.timers = TimerBoard().start(42000L,System.currentTimeMillis())
            h.reply = "Example"
        }
        waitUntil(5000) { onNodeWithContentDescription("Agent card").isDisplayed() }
        onNodeWithContentDescription("Open Kitchen timer").assertIsDisplayed()
        runOnIdle {
            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/adaptive.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun profilesSurviveReopening() {
        val store = Household(compose.activity)
        val original = store.active()
        val other = Member("second", "Second")
        store.save(other)
        store.select(other.id)
        store.store(other, listOf(Clip("Lunch", "Pasta")))
        store.setting(other, "awake", true)
        val reopened = Household(compose.activity)
        assertEquals(other, reopened.active())
        assertEquals("Pasta", reopened.clips(other).single().body)
        assertTrue(reopened.clips(original).isEmpty())
        assertFalse(reopened.setting(original, "awake"))
        reopened.remove(other.id)
        assertEquals(original, reopened.active())
        assertTrue(reopened.clips(other).isEmpty())
    }
}
