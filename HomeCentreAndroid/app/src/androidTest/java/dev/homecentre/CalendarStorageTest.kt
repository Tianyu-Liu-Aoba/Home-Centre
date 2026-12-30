package dev.homecentre

import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CalendarStorageTest {
    @Test fun encryptedImportAndDeletion() {
        val store = Household(InstrumentationRegistry.getInstrumentation().targetContext)
        val member = Member(UUID.randomUUID().toString(), "Calendar test")
        store.save(member)
        try {
            val date = LocalDate.now().plusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE)
            val event = listOf("BEGIN:VCALENDAR","VERSION:2.0","BEGIN:VEVENT","UID:1",
                "DTSTART;VALUE=DATE:$date","RRULE:FREQ=DAILY;COUNT=2","SUMMARY:School trip",
                "END:VEVENT","END:VCALENDAR").joinToString("\r\n")
            val file = readCalendar(event.byteInputStream())
            runBlocking {
                CalendarFiles(store, member).add("Family","",file)
                val reopened = CalendarFiles(store,member)
                val source = reopened.list(false,true).single()
                assertEquals(2, source.events.size)
                assertEquals("School trip", source.events.first().name)
                assertFalse(source.subscribed)
                assertFalse(store.calendarFiles(member.id).listFiles()!!.single().readText().contains("School trip"))
                reopened.remove(source.id)
                assertTrue(reopened.list(false,true).isEmpty())
                var response = file
                val remote = CalendarFiles(store,member) { url ->
                    assertEquals("https://calendar.example/test.ics?key=one",url)
                    response
                }
                remote.add("School", "webcal://calendar.example/test.ics?key=one", null)
                response = file.replace("School trip", "Museum visit")
                val changed = remote.list(true).single()
                assertTrue(changed.subscribed)
                assertEquals("Museum visit", changed.events.first().name)
                response = "<html>Sign in</html>"
                val cached = remote.list(true).single()
                assertTrue(cached.stale)
                assertEquals(changed.events, cached.events)
                assertEquals(changed.events, reopened.list(false,true).single().events)
            }
        } finally { store.remove(member.id) }
    }
}
