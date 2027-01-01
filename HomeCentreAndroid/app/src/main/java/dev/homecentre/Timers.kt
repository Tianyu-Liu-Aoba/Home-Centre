package dev.homecentre

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

private const val LEGACY_TIMER = "legacy"
private const val TIMER_ALERT = 7
private const val TIMER_CHANNEL = "timer"
private const val TIMER_FALLBACK_CHANNEL = "timer_alarm"

data class Countdown(val duration: Long = 300000, val end: Long = 0, val left: Long = duration) {
    fun remaining(now: Long) = if (end == 0L) left else (end - now).coerceIn(0L, duration)
    fun running(now: Long) = end > now
    fun toggle(now: Long) = if (running(now)) copy(end = 0, left = remaining(now))
        else copy(end = now + (remaining(now).takeIf { it > 0 } ?: duration))

    fun display(now: Long): String {
        val sec = (remaining(now) + 999) / 1000
        return if (sec >= 3600) String.format(Locale.ROOT, "%02d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60)
        else String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60)
    }
}

internal data class TimerEntry(val id: String, val number: Int, val countdown: Countdown) {
    val label get() = "Timer $number"
}

internal data class TimerBoard(val duration: Long = Countdown().duration, val entries: List<TimerEntry> = emptyList()) {
    fun start(duration: Long, now: Long): TimerBoard {
        val used = entries.mapTo(mutableSetOf()) { it.number }
        val number = (1..entries.size + 1).first { it !in used }
        val entry = TimerEntry(UUID.randomUUID().toString(), number, Countdown(duration, end = now + duration))
        return TimerBoard(duration, entries + entry)
    }

    fun toggle(id: String, now: Long) = copy(entries = entries.map {
        if (it.id == id) it.copy(countdown = it.countdown.toggle(now)) else it
    })

    fun remove(id: String) = copy(entries = entries.filterNot { it.id == id })

    fun primary(now: Long): TimerEntry? {
        val recent = entries.filter { it.countdown.end > 0 && now - it.countdown.end in 0L..89999L }
        return recent.maxByOrNull { it.countdown.end }
            ?: entries.filter { it.countdown.running(now) }.minByOrNull { it.countdown.end }
            ?: entries.firstOrNull { it.countdown.end == 0L }
            ?: entries.lastOrNull()
    }
}

internal class KitchenTimer(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("timer", Context.MODE_PRIVATE)
    private val alarm = ctx.getSystemService(AlarmManager::class.java)
    private val notices = ctx.getSystemService(NotificationManager::class.java)
    val exact get() = Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
    val notifications get() = notices.areNotificationsEnabled()

    fun read(): TimerBoard {
        prefs.getString("board", null)?.let { raw ->
            return runCatching {
                val json = JSONObject(raw)
                val entries = json.getJSONArray("entries")
                TimerBoard(json.getLong("duration"), List(entries.length()) { index ->
                    val entry = entries.getJSONObject(index)
                    TimerEntry(entry.getString("id"), entry.getInt("number"),
                        Countdown(entry.getLong("duration"), entry.getLong("end"), entry.getLong("left")))
                })
            }.getOrDefault(TimerBoard())
        }
        val duration = prefs.getLong("duration", Countdown().duration)
        val timer = Countdown(duration, prefs.getLong("end", 0), prefs.getLong("left", duration))
        val entries = if (timer.end != 0L || timer.left != timer.duration)
            listOf(TimerEntry(LEGACY_TIMER, 1, timer)) else emptyList()
        return TimerBoard(duration, entries)
    }

    fun set(board: TimerBoard) {
        val previous = read().entries.associateBy { it.id }
        val next = board.entries.associateBy { it.id }
        val entries = JSONArray()
        board.entries.forEach { entry ->
            entries.put(JSONObject().put("id", entry.id).put("number", entry.number)
                .put("duration", entry.countdown.duration).put("end", entry.countdown.end)
                .put("left", entry.countdown.left))
        }
        prefs.edit().putString("board", JSONObject().put("duration", board.duration)
            .put("entries", entries).toString()).apply()

        (previous.keys + next.keys).forEach { id ->
            val entry = next[id]
            if (previous[id] == entry) return@forEach
            TimerAlarmService.stop(id)
            PendingIntent.getBroadcast(ctx, 0, alarmIntent(id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                ?.let { alarm.cancel(it); it.cancel() }
            notices.cancel(id, TIMER_ALERT)
            if (id == LEGACY_TIMER) notices.cancel(TIMER_ALERT)
            if (entry != null && entry.countdown.end > 0L) schedule(entry)
        }
    }

    fun restoreAlarms(now: Long) {
        read().entries.filter { it.countdown.running(now) }.forEach(::schedule)
    }

    fun finished(id: String, end: Long): TimerEntry? {
        if (end <= 0L || end > System.currentTimeMillis()) return null
        return read().entries.firstOrNull { it.id == id && it.countdown.end == end }
    }

    fun announce(entry: TimerEntry, ringing: Boolean) {
        if (!notifications) return
        val channel = if (ringing) TIMER_CHANNEL else TIMER_FALLBACK_CHANNEL
        notices.createNotificationChannel(NotificationChannel(channel,
            if (ringing) "Kitchen timer" else "Timer alarm sound", NotificationManager.IMPORTANCE_HIGH).apply {
            if (!ringing) setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), timerAudio)
        })
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        notices.notify(entry.id, TIMER_ALERT, NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.home).setContentTitle("${entry.label} finished").setContentText("Time’s up")
            .setCategory(NotificationCompat.CATEGORY_ALARM).setContentIntent(open).setAutoCancel(true)
            .setSilent(ringing).build())
    }

    private fun alarmIntent(id: String) = Intent(ctx, TimerReceiver::class.java).apply {
        // Keep the original PendingIntent identity for a timer started before the update.
        if (id != LEGACY_TIMER) data = Uri.Builder().scheme("homecentre").authority("timer").appendPath(id).build()
    }

    private fun schedule(entry: TimerEntry) {
        val end = entry.countdown.end
        val pending = PendingIntent.getBroadcast(ctx, 0, alarmIntent(entry.id).putExtra("end", end),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (exact) {
            try {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pending)
                return
            } catch (_: SecurityException) {
                // Exact alarm access can be revoked between the check and scheduling.
            }
        }
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pending)
    }
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val clock = KitchenTimer(context)
        when (intent.action) {
            STOP_TIMER_ALARM -> {
                context.stopService(Intent(context, TimerAlarmService::class.java))
                return
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                clock.restoreAlarms(System.currentTimeMillis())
                return
            }
        }
        val id = intent.data?.lastPathSegment ?: LEGACY_TIMER
        val entry = clock.finished(id, intent.getLongExtra("end", 0)) ?: return
        clock.announce(entry, ringing = TimerAlarmService.start(context, entry))
    }
}
