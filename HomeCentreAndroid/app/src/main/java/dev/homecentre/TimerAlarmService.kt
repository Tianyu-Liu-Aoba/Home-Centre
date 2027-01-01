package dev.homecentre

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat

private const val RING_MILLIS = 30_000L
private const val ALARM_NOTICE = 8
private const val RINGING_CHANNEL = "timer_ringing"
internal const val STOP_TIMER_ALARM = "dev.homecentre.STOP_TIMER_ALARM"

internal val timerAudio = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ALARM)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

class TimerAlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val stops = mutableMapOf<String, Runnable>()
    private val wake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "homecentre:timer"
        ).apply { setReferenceCounted(false) }
    }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(timerAudio).build()
    private var tone: Ringtone? = null

    override fun onCreate() {
        super.onCreate()
        current = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(RINGING_CHANNEL, "Ringing timers", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
            }
        )
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra("timer").orEmpty()
        val entry = KitchenTimer(this).finished(id, intent?.getLongExtra("end", 0L) ?: 0L)
        ServiceCompat.startForeground(this, ALARM_NOTICE, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (entry == null) {
            if (stops.isEmpty()) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (entry.id in stops) return START_NOT_STICKY

        if (tone == null && !startTone()) {
            KitchenTimer(this).announce(entry, ringing = false)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val stop = Runnable { stopTimer(entry.id) }
        stops[entry.id] = stop
        ringing = stops.keys.toSet()
        wake.acquire(RING_MILLIS + 2_000L)
        handler.postDelayed(stop, RING_MILLIS)
        return START_NOT_STICKY
    }

    private fun startTone(): Boolean = runCatching {
        val source = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val player = RingtoneManager.getRingtone(this, source) ?: return@runCatching false
        tone = player
        player.audioAttributes = timerAudio
        player.isLooping = true
        audio.requestAudioFocus(focus)
        player.play()
        true
    }.getOrDefault(false)

    private fun notice(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getBroadcast(this, 0,
            Intent(this, TimerReceiver::class.java).setAction(STOP_TIMER_ALARM), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, RINGING_CHANNEL)
            .setSmallIcon(R.drawable.home).setContentTitle("Kitchen timer ringing").setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Stop alarm", stop).build())
            .apply {
                if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }.build()
    }

    private fun stopTimer(id: String) {
        val stop = stops.remove(id) ?: return
        handler.removeCallbacks(stop)
        ringing = stops.keys.toSet()
        if (stops.isEmpty()) {
            stopTone()
            stopSelf()
        }
    }

    private fun stopTone() {
        tone?.let {
            it.stop()
            audio.abandonAudioFocusRequest(focus)
        }
        tone = null
        if (wake.isHeld) wake.release()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stops.clear()
        stopTone()
        if (current === this) {
            current = null
            ringing = emptySet()
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private var current: TimerAlarmService? = null
        internal var ringing by mutableStateOf<Set<String>>(emptySet())
            private set

        internal fun stop(id: String) {
            current?.stopTimer(id)
        }

        internal fun start(context: Context, entry: TimerEntry): Boolean = runCatching {
            context.startForegroundService(Intent(context, TimerAlarmService::class.java)
                .putExtra("timer", entry.id).putExtra("end", entry.countdown.end))
        }.isSuccess
    }
}
