package dev.homecentre

import android.app.*
import android.content.*
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService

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
