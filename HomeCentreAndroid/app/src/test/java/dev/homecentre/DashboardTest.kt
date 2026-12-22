package dev.homecentre

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1200dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun tabletDashboard(): Unit = with(compose) {
        onNodeWithText("Home Centre").assertIsDisplayed()
        onNodeWithText("Quick controls").assertIsDisplayed()
        onNodeWithText("Timer").assertIsDisplayed()
        runOnIdle {
            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/tablet.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
