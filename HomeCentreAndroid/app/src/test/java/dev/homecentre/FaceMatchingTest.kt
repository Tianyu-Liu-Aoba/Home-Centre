package dev.homecentre

import org.junit.Assert.*
import org.junit.Test

class FaceMatchingTest {
    private val a = Member("a", "A")
    private val b = Member("b", "B")
    private fun vector(vararg coordinates: Float) = FaceVector(coordinates.copyOf(FaceVector.SIZE))
    private val first = vector(1f)
    private val second = vector(0f, 1f)
    private val people = mapOf(a to first, b to second)

    @Test fun lightTriggerIgnoresNoiseAndFiresForAnArrival() {
        val light = LightChange()
        assertFalse(light.sample(Float.NaN))
        assertFalse(light.sample(100f))
        assertFalse(light.sample(98f))
        assertTrue(light.sample(65f))
        assertFalse(light.sample(64f))
        assertTrue(light.sample(99f))
        assertFalse(LightChange().run { sample(1f); sample(2f) })
    }

    @Test fun automaticSwitchRequiresAStrongerMatchAndLead() {
        val scan = FaceScan(people, null, automatic = true)
        // Both would be eligible for manual confirmation.
        for (v in listOf(vector(.54f, 0f, .84f), vector(.76f, .64f))) {
            val manual = FaceScan(people, null)
            repeat(2) { manual.accept(v) }
            assertEquals(FaceResult.Found(a), manual.accept(v))
            repeat(3) { assertTrue(scan.accept(v) is FaceResult.Guide) }
        }
        repeat(2) { assertTrue(scan.accept(first) is FaceResult.Guide) }
        assertEquals(FaceResult.Found(a), scan.accept(first))
    }

    @Test fun requiresConsecutiveClearMatches() {
        val scan = FaceScan(people, null)
        repeat(2) { assertTrue(scan.accept(first) is FaceResult.Guide) }
        scan.reset("No face")
        assertTrue(scan.accept(first) is FaceResult.Guide)
        repeat(2) { assertTrue(scan.accept(second) is FaceResult.Guide) }
        assertEquals(FaceResult.Found(b), scan.accept(second))
    }

    @Test fun continuousStreamCanChangePeopleWithoutRestarting() {
        val scan = FaceScan(people, null, automatic = true)
        for ((person, face) in listOf(a to first, b to second, a to first)) {
            repeat(2) { assertTrue(scan.accept(face) is FaceResult.Guide) }
            repeat(60) { assertEquals(FaceResult.Found(person), scan.accept(face)) }
        }
    }

    @Test fun unknownAndCloseScoresBreakAStreak() {
        val scan = FaceScan(people, null)
        for (uncertain in listOf(vector(0f, 0f, 1f), vector(1f, 1.02f))) {
            repeat(2) { assertTrue(scan.accept(first) is FaceResult.Guide) }
            repeat(4) { assertTrue(scan.accept(uncertain) is FaceResult.Guide) }
        }
        assertTrue(scan.accept(first) is FaceResult.Guide)
    }

    @Test fun enrolmentRejectsDuplicatesAndMixedSubjects() {
        val scan = FaceScan(mapOf(b to second), a)
        repeat(2) { assertTrue(scan.accept(first) is FaceResult.Guide) }
        repeat(2) { assertTrue(scan.accept(second) is FaceResult.Guide) }
        assertTrue(scan.accept(second) is FaceResult.Stop)
    }

    @Test fun averageTemplateSurvivesStorageAndChangesInPose() {
        val scan = FaceScan(emptyMap(), a)
        scan.accept(first)
        scan.accept(vector(2f, 0.1f))
        val result = scan.accept(vector(1f, -0.1f)) as FaceResult.Enrol
        val saved = FaceVector.decode(result.vector.encode())
        assertTrue(saved.similarity(first) > 0.99)
        assertTrue(saved.similarity(second) < 0.1)
    }

    @Test fun invalidTemplatesFailClosed() {
        assertThrows(IllegalArgumentException::class.java) { FaceVector.decode("1,2") }
        assertThrows(IllegalArgumentException::class.java) { vector(0f) }
        assertThrows(IllegalArgumentException::class.java) { vector(Float.NaN) }
    }
}
