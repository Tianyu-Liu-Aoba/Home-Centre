package dev.homecentre

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ProfileFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun openDashboardAction(label: String) = with(compose) {
        fun visible(description: String) =
            onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        waitUntil(12000) { visible(label) || visible("Wall menu") }
        if (visible("Wall menu")) {
            onNodeWithContentDescription("Wall menu").performClick()
            onNodeWithText(label).performClick()
        } else onNodeWithContentDescription(label).performClick()
        Unit
    }

    // Opt in on an emulator with a synthetic front camera and CAMERA already granted.
    @Test fun frontCameraScanCanBeCancelled(): Unit = with(compose) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("emulatedCamera") == "true")
        val store = Household(activity)
        val original = store.active()
        assumeTrue(!store.hasFace(original))
        openDashboardAction("Profiles")
        onNodeWithText("Face recognition").performClick()
        onNodeWithText("Set up face for ${original.name}").performScrollTo().performClick()
        waitUntil(24000) {
            onAllNodesWithText("Look at the front camera.").fetchSemanticsNodes().isNotEmpty() ||
                onAllNodesWithText("Back to profiles").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Look at the front camera.").assertExists()
        onNodeWithText("Cancel scan").performScrollTo().performClick()
        onNodeWithText("Back to profiles").assertExists()
        assertFalse(store.hasFace(original))
        assertEquals(original, store.active())
    }

    @Test fun automaticSwitchRespectsDashboardAndManualSelection(): Unit = with(compose) {
        val h = ViewModelProvider(activity)[Hub::class.java]
        val original = h.member
        val other = Member(UUID.randomUUID().toString(), "Face test")
        val hit = FaceResult.Found(other)
        val stored = h.storage.autoFaceSwitch
        runOnIdle {
            try {
                h.storage.save(other)
                h.storage.saveFace(other, FaceVector(FloatArray(128) { 1f }))
                h.storage.autoFaceSwitch = false
                assertFalse(h.acceptAutomaticFace(original, hit))
                h.storage.autoFaceSwitch = true
                h.pairing = "test"
                assertFalse(h.acceptAutomaticFace(original, hit))
                h.pairing = null
                h.sheet = Sheet.PEOPLE
                assertFalse(h.acceptAutomaticFace(original, hit))
                h.sheet = null
                assertFalse(h.acceptAutomaticFace(original, FaceResult.Stop("Unknown")))
                assertTrue(h.acceptAutomaticFace(original, hit))
                assertEquals(other, h.storage.active())
                h.switchTo(original.id)
                assertFalse(h.acceptAutomaticFace(original, hit))
                assertEquals(original, h.storage.active())
            } finally {
                h.pairing = null
                h.sheet = null
                if (h.member != original) h.switchTo(original.id)
                h.storage.remove(other.id)
                h.storage.autoFaceSwitch = stored
            }
        }
    }

    @Test fun automaticScanReleasesTheFrontCamera(): Unit = with(compose) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("emulatedCamera") == "true")
        val store = Household(activity)
        assumeTrue(!store.autoFaceSwitch && store.members().none(store::hasFace))
        val camera = activity.getSystemService(CameraManager::class.java)
        val front = camera.cameraIdList.first {
            camera.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_FRONT
        }
        val opened = AtomicBoolean()
        val closed = AtomicBoolean()
        val observer = object : CameraManager.AvailabilityCallback() {
            override fun onCameraUnavailable(id: String) { if (id == front) opened.set(true) }
            override fun onCameraAvailable(id: String) { if (id == front && opened.get()) closed.set(true) }
        }
        val other = Member(UUID.randomUUID().toString(), "Face test")
        val original = store.active()
        try {
            camera.registerAvailabilityCallback(activity.mainExecutor, observer)
            store.save(other)
            store.saveFace(other, FaceVector(FloatArray(128) { 1f }))
            openDashboardAction("Profiles")
            onNodeWithText("Face recognition").performClick()
            onNodeWithText("Switch automatically").assertIsOff().performClick()
            waitUntil(5000) { store.autoFaceSwitch }
            onNodeWithText("Fast").assertIsSelected()
            assertFalse(opened.get())
            onNodeWithContentDescription("Close").performClick()
            waitUntil(15000) { opened.get() }
            waitUntil(15000) { onAllNodesWithContentDescription("Face camera active").fetchSemanticsNodes().isNotEmpty() }
            val h = ViewModelProvider(activity)[Hub::class.java]
            val battery = activity.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val plugged = battery?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
            assertEquals(plugged, h.faceKeepAwake)
            val initialLayout = h.focusMode
            try {
                runOnIdle { h.useFocusMode(!initialLayout) }
                waitForIdle()
                onNodeWithContentDescription("Face camera active").assertExists()
                runOnIdle { h.switchTo(other.id) }
                waitForIdle()
                onNodeWithContentDescription("Face camera active").assertExists()
                runOnIdle { h.useFocusMode(true) }
                onNodeWithContentDescription("Wall menu").assertExists()
                onNodeWithContentDescription("Face camera active").assertExists()
            } finally {
                runOnIdle {
                    h.switchTo(original.id)
                    h.useFocusMode(initialLayout)
                }
            }
            android.os.SystemClock.sleep(5000)
            assertFalse("Fast must keep one camera session across layout and profile changes", closed.get())
            openDashboardAction("Profiles")
            waitUntil(15000) { closed.get() }
            assertFalse(h.faceKeepAwake)
            opened.set(false)
            closed.set(false)
            onNodeWithText("Face recognition").performClick()
            onNodeWithText("Balanced").performScrollTo().performClick()
            assertEquals(FaceCheckMode.BALANCED, store.faceCheckMode)
            onNodeWithContentDescription("Close").performScrollTo().performClick()
            waitUntil(15000) { closed.get() }
            assertEquals(original, store.active())
            if (InstrumentationRegistry.getArguments().getString("emulatedLight") == "true") {
                openDashboardAction("Profiles")
                onNodeWithText("Face recognition").performClick()
                onNodeWithText("Light changes only").performScrollTo().performClick()
                opened.set(false)
                closed.set(false)
                onNodeWithContentDescription("Close").performScrollTo().performClick()
                android.os.SystemClock.sleep(5000)
                assertFalse("Light-only mode should wait for a change", opened.get())
                android.util.Log.i("FaceTest", "Ready for simulated light change")
                waitUntil(30000) { closed.get() }
            }
            openDashboardAction("Profiles")
            onNodeWithText("Face recognition").performClick()
            onNodeWithText("Switch automatically").assertIsOn().performClick()
            assertFalse(store.autoFaceSwitch)
        } finally {
            camera.unregisterAvailabilityCallback(observer)
            store.autoFaceSwitch = false
            store.remove(other.id)
        }
    }

    @Test fun switchAndSave() = with(compose) {
        val store = Household(activity)
        val original = store.active()
        val before = store.clips(original)
        val name = "Test" + System.currentTimeMillis().toString().takeLast(7)
        try {
            openDashboardAction("Profiles")
            onNodeWithText("Face recognition").performClick()
            onNodeWithText("Back to profiles").performScrollTo().performClick()
            onNodeWithText("New profile name").performTextInput(name)
            onNodeWithText("Create & switch").performScrollTo().performClick()
            onNodeWithText("Create & switch").assertDoesNotExist()
            val second = store.active()
            assertEquals(name, second.name)
            val binding = Account("https://example.org", "local-test", "agent")
            store.bind(second, Provider.AGENT, binding)
            assertEquals(binding, store.account(second, Provider.AGENT))
            assertNull(store.account(second, Provider.HOME))
            openDashboardAction("Control centre")
            onNodeWithText("Saved").performClick()
            onNodeWithText("Add item").performClick()
            onNodeWithText("Recipe, note or link").performTextInput("Toast and jam")
            onNodeWithText("Save to $name").performScrollTo().performClick()
            onAllNodesWithText("Toast and jam").onFirst().assertExists()
            onNodeWithContentDescription("Profiles").performClick()
            onNodeWithText(original.name, useUnmergedTree = true).performClick()
            openDashboardAction("Control centre")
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


