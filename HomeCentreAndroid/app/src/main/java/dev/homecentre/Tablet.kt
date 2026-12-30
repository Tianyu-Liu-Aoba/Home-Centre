package dev.homecentre

import android.app.*
import android.content.*
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.service.notification.NotificationListenerService
import java.util.Locale

class PlaybackAccess : NotificationListenerService() {
    override fun onListenerConnected() { current = this }
    override fun onListenerDisconnected() { if (current === this) current = null }
    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }
    companion object {
        @Volatile private var current: PlaybackAccess? = null
        // Only opted-in profiles request counts. No message extras or content intents.
        fun counts(): Map<String, Int> {
            val listener = current ?: return emptyMap()
            return runCatching {
                listener.activeNotifications.orEmpty().asSequence()
                    .filter { it.user == android.os.Process.myUserHandle() && it.packageName != listener.packageName }
                    .filter { it.isClearable && !it.isOngoing && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
                    .filter { it.notification.visibility != Notification.VISIBILITY_SECRET &&
                        it.notification.category !in setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_SERVICE) }
                    .sortedByDescending { it.postTime }
                    .groupingBy { it.packageName }.eachCount()
            }.getOrDefault(emptyMap())
        }
    }
}

class Music(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val component = ComponentName(context, PlaybackAccess::class.java)
    val allowed get() = context.getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(component)
    fun current(): MediaController? = runCatching {
        val controllers = context.getSystemService(MediaSessionManager::class.java).getActiveSessions(component)
        controllers.firstOrNull { it.playing } ?: controllers.firstOrNull()
    }.getOrNull()
    fun command(action: String): Boolean {
        val player = current() ?: return false
        with(player.transportControls) {
            when (action) {
                "toggle" -> if (player.playing) pause() else play()
                "previous" -> skipToPrevious()
                "next" -> skipToNext()
                else -> return false
            }
        }
        return true
    }
    val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
        audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    fun volume(level: Float) = audio.setStreamVolume(AudioManager.STREAM_MUSIC,
        (level.coerceIn(0f, 1f) * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) + .5f).toInt(), 0)
}
val MediaController.playing get() = playbackState?.state == PlaybackState.STATE_PLAYING
val MediaController.song get() = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
val MediaController.artist get() = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)

data class Countdown(val duration: Long = 300000, val end: Long = 0, val left: Long = duration) {
    fun remaining(now: Long) = if (end == 0L) left else (end - now).coerceIn(0L, duration)
    fun running(now: Long) = end > now
    fun toggle(now: Long) = if (running(now)) copy(end = 0, left = remaining(now))
        else copy(end = now + (remaining(now).takeIf { it > 0 } ?: duration))
    fun display(now: Long): String {
        val sec = (remaining(now) + 999) / 1000
        return if (sec >= 3600) String.format(Locale.ROOT, "%02d:%02d:%02d", sec/3600, sec/60%60, sec%60)
        else String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60)
    }
}

class KitchenTimer(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("timer", Context.MODE_PRIVATE)
    private val alarm = ctx.getSystemService(AlarmManager::class.java)
    private val notices = ctx.getSystemService(NotificationManager::class.java)
    val exact get() = Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
    val notifications get() = notices.areNotificationsEnabled()
    fun read() = Countdown(prefs.getLong("duration", 300000), prefs.getLong("end", 0),
        prefs.getLong("left", 300000))
    fun set(timer: Countdown) {
        val intent = Intent(ctx, TimerReceiver::class.java).putExtra("end", timer.end)
        val pending = PendingIntent.getBroadcast(ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        alarm.cancel(pending)
        notices.cancel(7)
        prefs.edit().putLong("duration", timer.duration).putLong("end", timer.end)
            .putLong("left", timer.left).apply()
        if (timer.end > 0) {
            if (exact) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.end, pending)
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.end, pending)
        }
    }
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val timer = KitchenTimer(context).read()
        if (timer.end == 0L || timer.end != intent.getLongExtra("end", 0) || timer.running(System.currentTimeMillis())) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("timer", "Kitchen timer", NotificationManager.IMPORTANCE_HIGH))
        if (!manager.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(7, Notification.Builder(context, "timer")
            .setSmallIcon(R.drawable.home).setContentTitle("Time’s up").setContentText("Your kitchen timer has finished.")
            .setContentIntent(open).setAutoCancel(true).build())
    }
}
