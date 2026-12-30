package dev.homecentre

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.*
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.app.ServiceCompat
import io.github.yukarikaname.openchromecast.ReceiverPlayer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private const val CHANNEL = "casting"
private const val NOTICE = 42
private const val STOP = "dev.homecentre.STOP_RECEIVING"

internal object Casting {
    val air = MutableStateFlow<Session?>(null)
    val cast = MutableStateFlow<Session?>(null)
    val failure = MutableStateFlow(false)
    @Composable fun session(apple: Boolean) = (if (apple) air else cast).collectAsState().value
    private fun prefs(context: Context) = context.getSharedPreferences("receivers", Context.MODE_PRIVATE)
    fun enabled(context: Context) = prefs(context).getBoolean("background", false)
    fun set(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("background", on).apply()
        failure.value = false
        if (on) restore(context)
        else context.stopService(Intent(context, CastingService::class.java))
    }
    fun restore(context: Context) {
        if (enabled(context)) runCatching {
            context.startForegroundService(Intent(context, CastingService::class.java))
        }.onFailure { failure.value = true }
    }
}

class ReceiverBoot : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Casting.restore(context)
    }
}

class CastingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitoring: Job? = null
    private var restart: Job? = null
    private var network: Network? = null
    private lateinit var connectivity: ConnectivityManager
    private lateinit var wake: PowerManager.WakeLock
    private var lastNotice = ""
    private var registered = false
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(next: Network) {
            scope.launch {
                if (network != next) {
                    network = next
                    restart?.cancel()
                    restart = scope.launch { delay(900); connect() }
                }
            }
        }
        override fun onLost(lost: Network) {
            scope.launch {
                if (network == lost) {
                    network = null
                    restart?.cancel()
                    disconnect()
                    notifyState("Waiting for Wi-Fi or Ethernet")
                }
            }
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        connectivity = getSystemService(ConnectivityManager::class.java)
        wake = getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "homecentre:playback").apply { setReferenceCounted(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Background receivers", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
            })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !Casting.enabled(this)) {
            Casting.set(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!registered) {
            notifyState("Waiting for Wi-Fi or Ethernet")
            registered = true
            connectivity.registerNetworkCallback(NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build(), callback)
        }
        return START_STICKY
    }

    private fun connect() {
        if (network == null) return
        disconnect()
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        val apple = AirPlayReceiver(applicationContext)
        val player = ReceiverPlayer(applicationContext)
        val airSession = Session(apple, null, wifi)
        val castSession = Session(null, player, wifi)
        Casting.air.value = airSession
        Casting.cast.value = castSession
        receiverWorker.execute { airSession.start(); castSession.start() }
        monitoring = scope.launch {
            combine(apple.audioActive, apple.mirroring, player.nowPlaying, apple.track) { audio, video, song, track ->
                val castPlaying = song?.state in listOf("PLAYING","BUFFERING")
                val active = audio || video || castPlaying
                val label = when {
                    video || audio -> track?.let { "AirPlay · ${it.label}" } ?: "Receiving AirPlay"
                    castPlaying -> "Receiving Google Cast"
                    else -> null
                }
                label to active
            }.distinctUntilChanged().combine(combine(apple.advertised, apple.discoveryFailed,
                airSession.error, castSession.ready, castSession.error) { name, failed, airError, ready, castError ->
                val air = if (failed || airError != null) "unavailable" else name ?: "starting"
                val cast = if (castError != null) "unavailable" else if (ready) "Home Centre" else "starting"
                "AirPlay · $air   Cast · $cast"
            }) { (label, active), status -> (label ?: status) to active }
                .collect { (label, active) -> notifyState(label, active) }
        }
    }

    private fun notifyState(label: String, playing: Boolean = false) {
        if (playing && !wake.isHeld) wake.acquire()
        if (!playing && wake.isHeld) wake.release()
        if (lastNotice == label) return
        lastNotice = label
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, CastingService::class.java)
            .setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.home)
            .setContentTitle("Home Centre receivers").setContentText(label).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Turn off", stop).build()).build()
        val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
            (if (playing) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        ServiceCompat.startForeground(this, NOTICE, notice, types)
    }

    private fun disconnect() {
        monitoring?.cancel()
        if (wake.isHeld) wake.release()
        val air = Casting.air.getAndUpdate { null }
        val cast = Casting.cast.getAndUpdate { null }
        cast?.player?.release()
        receiverWorker.execute { air?.close(); cast?.close() }
    }

    override fun onDestroy() {
        if (registered) connectivity.unregisterNetworkCallback(callback)
        scope.cancel()
        disconnect()
        super.onDestroy()
    }
}

@Composable fun BackgroundOption() {
    val ctx = activity
    val apple = Casting.session(true)
    val cast = Casting.session(false)
    val failed by Casting.failure.collectAsState()
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var enabled by remember { mutableStateOf(Casting.enabled(ctx)) }
    LaunchedEffect(apple,cast,failed) { enabled = Casting.enabled(ctx) }
    Toggle("Keep AirPlay and Cast on", enabled) {
        enabled = it
        Casting.set(ctx, it)
        if (it && Build.VERSION.SDK_INT >= 33) request.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    Text("Both receivers start after reboot for all profiles. Anyone on the network can start AirPlay without a password or send Cast links. Use trusted Wi-Fi only.", style = MaterialTheme.typography.bodyMedium)
    if (enabled) {
        val name = apple?.air?.advertised?.collectAsState()?.value
        val airIssue = apple?.error?.collectAsState()?.value != null || apple?.air?.discoveryFailed?.collectAsState()?.value == true
        val castIssue = cast?.error?.collectAsState()?.value != null
        val ready = cast?.ready?.collectAsState()?.value == true
        Text(when {
            failed -> "Android blocked startup. Turn receivers off and back on."
            apple == null -> "Waiting for Wi-Fi or Ethernet…"
            else -> "AirPlay  ·  ${if (airIssue) "Unavailable" else name ?: "Starting…"}\nGoogle Cast  ·  ${if (castIssue) "Unavailable" else if (ready) "Home Centre" else "Starting…"}"
        })
        cast?.player?.error?.collectAsState()?.value?.let { Text(it, color = colors.error) }
        if (airIssue || castIssue) Text("Close other receivers, then turn this switch off and back on.")
    }
}
