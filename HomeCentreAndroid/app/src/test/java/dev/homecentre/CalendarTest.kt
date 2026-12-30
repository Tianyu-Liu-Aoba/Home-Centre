package dev.homecentre

import java.time.*
import org.junit.Test
import org.junit.Assert.*

class CalendarTest {
    @Test fun localMatchesMustBeFreshAndUnambiguous() {
        val people = listOf(Member("a","A"), Member("b","B"), Member("c","C"))
        fun suggest(vararg matches: LocalMatch) = candidate(matches.toList(),15000,people,"a")
        val hit = LocalMatch("b",14000)
        assertEquals(people[1],suggest(hit, hit))
        assertNull(suggest(hit,LocalMatch("c",14000)))
        assertNull(suggest(LocalMatch("a",14000)))
        assertNull(suggest(LocalMatch("missing",14000)))
        assertNull(suggest(LocalMatch("b",100)))
        assertNull(suggest(LocalMatch("b",20000)))
        assertTrue(RecognitionPorts().adapters.isEmpty())
    }
    private val day = LocalDate.of(2026,12,10)
    private fun parse(lines: String) = parseCalendar(
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nX-WR-CALNAME:Family\r\n" +
            lines.trimIndent().replace("\n","\r\n") + "\r\nEND:VCALENDAR\r\n", day)

    @Test fun recurringAndModifiedInstances() {
        val feed = parse("""
            BEGIN:VEVENT
            UID:yoga
            DTSTART:20261210T100000Z
            DTEND:20261210T110000Z
            RRULE:FREQ=DAILY;COUNT=4
            EXDATE:20261211T100000Z
            SUMMARY:Yoga
            END:VEVENT
            BEGIN:VEVENT
            UID:yoga
            RECURRENCE-ID:20261212T100000Z
            DTSTART:20261212T120000Z
            SUMMARY:Yoga moved
            END:VEVENT
        """)
        assertEquals("Family",feed.title)
        assertEquals(listOf("Yoga","Yoga moved","Yoga"),feed.events.map { it.name })
        assertEquals(Instant.parse("2026-12-12T12:00:00Z"),feed.events[1].start)
        assertEquals(3600L,Duration.between(feed.events.first().start,feed.events.first().end).seconds)
    }
    @Test fun allDayAndZone() {
        val feed = parse("""
            BEGIN:VEVENT
            UID:party
            DTSTART;VALUE=DATE:20261212
            SUMMARY:Birthday
            END:VEVENT
            BEGIN:VEVENT
            UID:call
            DTSTART;TZID=America/New_York:20261210T090000
            SUMMARY:Call
            END:VEVENT
            BEGIN:VEVENT
            UID:skip
            STATUS:CANCELLED
            DTSTART:20261210T100000Z
            END:VEVENT
        """)
        assertEquals(2,feed.events.size)
        assertTrue(feed.events.last().allDay)
        assertEquals(LocalDate.of(2026,12,12),feed.events.last().start.atZone(ZoneId.systemDefault()).toLocalDate())
        assertEquals(Instant.parse("2026-12-10T14:00:00Z"),feed.events.first().start)
    }
    @Test fun acceptsWebcalAndPrivateQuery() {
        assertEquals("https://host.example/ab?x=9", subscriptionUrl("webcal://host.example/ab?x=9"))
        assertTrue(runCatching { subscriptionUrl("file:///foo.ics") }.isFailure)
        assertTrue(runCatching { parseCalendar("not a calendar") }.isFailure)
    }
    @Test fun protocolSelection() {
        assertEquals(listOf(AIRPLAYER,AIRSCREEN),receiverPackages(Sheet.AIRPLAY))
        assertEquals(listOf(AIRSCREEN),receiverPackages(Sheet.CAST))
        assertTrue(receiverPackages(Sheet.MUSIC).isEmpty())
    }
}
