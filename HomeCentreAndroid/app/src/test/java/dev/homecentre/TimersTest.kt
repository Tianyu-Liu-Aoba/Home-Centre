package dev.homecentre

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TimersTest {
    @Test fun alarmsAndAlertsAreIndependentEvenWhenTimersFinishTogether() {
        val app = RuntimeEnvironment.getApplication()
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val notices = shadowOf(app.getSystemService(NotificationManager::class.java))
        notices.setNotificationsEnabled(true)
        val clock = KitchenTimer(app)
        val now = System.currentTimeMillis()
        val board = TimerBoard().start(30000, now).start(30000, now)
        val (first, second) = board.entries
        clock.set(board)

        val broadcasts = alarms.scheduledAlarms.associate { alarm ->
            val intent = shadowOf(alarm.operation).savedIntent
            intent.data?.lastPathSegment to intent
        }
        assertEquals(setOf(first.id, second.id), broadcasts.keys)
        assertEquals(board, KitchenTimer(app).read())

        val paused = board.toggle(first.id, now + 5000)
        clock.set(paused)
        assertEquals(25000L, clock.read().entries.first().countdown.remaining(now + 9000))
        assertEquals(second, clock.read().entries.last())
        assertEquals(second.id, shadowOf(alarms.scheduledAlarms.single().operation).savedIntent.data?.lastPathSegment)
        val resumed = paused.toggle(first.id, now + 10000)
        clock.set(resumed)
        assertEquals(listOf(now + 30000, now + 35000), alarms.scheduledAlarms.map { it.triggerAtTime })

        clock.set(TimerBoard(entries = board.entries.map {
            it.copy(countdown = it.countdown.copy(end = now - 1))
        }))
        val receiver = TimerReceiver()
        receiver.onReceive(app, broadcasts.getValue(first.id))
        assertTrue(notices.allNotifications.isEmpty())
        board.entries.forEach { entry ->
            receiver.onReceive(app, broadcasts.getValue(entry.id).putExtra("end", now - 1))
        }
        assertEquals(setOf("Timer 1 finished", "Timer 2 finished"), notices.allNotifications.map {
            it.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        }.toSet())
        clock.set(clock.read().remove(first.id))
        assertEquals("Timer 2 finished", notices.allNotifications.single().extras.getCharSequence(Notification.EXTRA_TITLE))
    }

    @Test fun priorTimerAndPresetSurviveTheUpgrade() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("timer", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val end = now + 95000L
        prefs.edit().putLong("duration", 120000).putLong("end", end).putLong("left", 120000).apply()
        val clock = KitchenTimer(app)
        val prior = clock.read()
        val timer = prior.entries.single()
        assertEquals(120000L, prior.duration)
        assertEquals(end, timer.countdown.end)
        clock.restoreAlarms(now)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val legacy = shadowOf(alarms.scheduledAlarms.single().operation).savedIntent
        assertNull(legacy.data)
        assertEquals(end, legacy.getLongExtra("end", 0))

        clock.set(prior.start(60000, now))
        assertEquals(timer, clock.read().entries.first())
        assertEquals(2, alarms.scheduledAlarms.size)
        clock.set(clock.read().remove(timer.id))
        assertEquals(60000L, clock.read().duration)
        assertEquals("Timer 2", clock.read().entries.single().label)
        assertEquals(1, alarms.scheduledAlarms.size)
    }
}
