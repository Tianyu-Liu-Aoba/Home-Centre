package dev.homecentre

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class FaceRecognitionTest {
    @Test fun bundledModelsAndEncryptedProfileLifecycle() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val engine = FaceEngine(context.assets)
        val store = Household(context)
        val member = Member(UUID.randomUUID().toString(), "Face test")
        // Public-domain NASA fixture, included only in the test APK.
        val photo = instrumentation.context.assets.open("astronaut.png").use { BitmapFactory.decodeStream(it) }
        val portrait = Bitmap.createBitmap(photo, 80, 0, 300, 300)
        val enrol = FaceScan(emptyMap(), member)
        val blank = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        assertEquals(FaceResult.Guide("Look at the front camera."), engine.analyse(blank, 90, enrol))
        val pair = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
        Canvas(pair).apply {
            drawBitmap(portrait, 0f, 0f, null)
            drawBitmap(portrait, 300f, 0f, null)
        }
        assertEquals(FaceResult.Guide("Only one person should be in view."), engine.analyse(pair, 0, enrol))
        repeat(2) { assertTrue(engine.analyse(portrait, 0, enrol) is FaceResult.Guide) }
        val face = (engine.analyse(portrait, 0, enrol) as FaceResult.Enrol).vector
        store.save(member)
        try {
            store.saveFace(member, face)
            val saved = store.value(member, "sface-2021dec")
            assertTrue(saved.isNotBlank())
            assertNotEquals(face.encode(), saved)
            val reopened = Household(context).enrolledFaces().getValue(member)
            val match = FaceScan(mapOf(member to reopened), null, automatic = true)
            val rotated = Bitmap.createBitmap(photo, 90, 15, 270, 280, Matrix().apply { setRotate(90f) }, true)
            repeat(2) { assertTrue(engine.analyse(rotated, 270, match) is FaceResult.Guide) }
            assertEquals(FaceResult.Found(member), engine.analyse(rotated, 270, match))
            store.forgetFace(member)
            assertFalse(store.hasFace(member))
            store.saveFace(member, face)
        } finally { store.remove(member.id) }
        assertFalse(store.hasFace(member))
    }
}
