package dev.homecentre

import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Airplay
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.PlayerView
import io.github.seancheung.airplayer.ui.MirroringView
import io.github.yukarikaname.openchromecast.ReceiverPlayer
import io.github.yukarikaname.openchromecast.ReceiverService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

private const val DISPLAY_NAME = "Home Centre"
private const val CAST_PORT = 8009

// Native shutdown joins worker threads. Queue it off the UI thread and always
// finish teardown before starting another receiver, including across rotation.
internal val receiverWorker = Executors.newSingleThreadExecutor()

class ReceiverActivity : ComponentActivity() {
    private val apple by lazy { intent.getBooleanExtra("airplay", true) }
    private val shared by lazy { intent.getBooleanExtra("shared", false) }
    private var session by mutableStateOf<Session?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            val store = remember { Household(this) }
            val member = remember { store.active() }
            val fonts = remember { store.typeSettings(member) }
            val seeds = wallpaperSeeds(remember { store.value(member, "wallpaper") })
            val index = remember { store.value(member,"accent").toIntOrNull() ?: 3 }
            val style = remember { readScheme(store.value(member,"scheme")) }
            val seed = seeds.getOrNull(index)
            val scheme = remember(seed) { seed?.let { tonal(it,style,true).material() } ?: darkColorScheme() }
            val shades = remember(seed) { seed?.let { accents(it,style) } ?: Accents() }
            CompositionLocalProvider(LocalAccents provides shades) {
                TypeScope(fonts) {
                    CentreTheme(scheme, fonts.typography) {
                        val active = if (shared) Casting.session(apple) else session
                        if (shared && active == null) LaunchedEffect(Unit) { finish() }
                        active?.let { key(it) { ReceiverScreen(it, shared) { finish() } } }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (shared) return
        val current = Session(
            if (apple) AirPlayReceiver(applicationContext) else null,
            if (apple) null else ReceiverPlayer(applicationContext),
            applicationContext.getSystemService(WifiManager::class.java)
        )
        session = current
        receiverWorker.execute { current.start() }
    }

    override fun onStop() {
        session?.let { current ->
            session = null
            current.player?.release()
            receiverWorker.execute { current.close() }
        }
        super.onStop()
    }
}

internal class Session(
    val air: AirPlayReceiver?,
    val player: ReceiverPlayer?,
    private val wifi: WifiManager?
) {
    val error = MutableStateFlow<String?>(null)
    val ready = MutableStateFlow(false)
    private var multicast: WifiManager.MulticastLock? = null
    private var castStarted = false
    private var closed = false

    fun start() {
        runCatching {
            if (air != null) {
                air.start(DISPLAY_NAME)
            } else {
                multicast = wifi?.createMulticastLock("homecentre_cast")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
                check(!castListening())
                castStarted = ReceiverService.nativeStart(CAST_PORT, DISPLAY_NAME, checkNotNull(player))
                // nativeStart starts a thread. Only show the name once it is listening.
                check(castStarted && (1..40).any { Thread.sleep(100); castListening() })
            }
            ready.value = true
        }.onFailure {
            error.value = "Couldn’t start receiving. Close other receivers and check Wi-Fi."
            close()
        }
    }

    private fun castListening() = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", CAST_PORT), 150) }
        true
    }.getOrDefault(false)

    fun close() {
        if (closed) return
        closed = true
        air?.close()
        multicast?.release()
        multicast = null
        if (castStarted) ReceiverService.nativeStop()
        castStarted = false
    }
}

@Composable private fun ReceiverScreen(session: Session, shared: Boolean, exit: () -> Unit) {
    val air = session.air
    val player = session.player
    val ready by session.ready.collectAsState()
    val error by session.error.collectAsState()
    val name = air?.advertised?.collectAsState()?.value ?: if (air == null && ready) DISPLAY_NAME else null
    val playing = player?.nowPlaying?.collectAsState()?.value
    val audio = air?.audioActive?.collectAsState()?.value == true
    val track = air?.track?.collectAsState()?.value
    val art = if (audio) air?.cover?.collectAsState()?.value else null
    val active = air?.mirroring?.collectAsState()?.value == true || player?.video?.collectAsState()?.value == true
    val failed = error ?: player?.error?.collectAsState()?.value ?:
        if (air?.discoveryFailed?.collectAsState()?.value == true) "Wi-Fi discovery failed. Reopen the receiver." else null
    var controls by remember(active) { mutableStateOf(true) }
    LaunchedEffect(active, controls) {
        if (active && controls) { delay(3200); controls = false }
    }
    val tint = if (air != null) mint else sky
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        if (air != null) {
            MirroringView({ air.video.setSurface(it) }, { air.video.setSurface(null) },
                air.aspect.collectAsState().value)
        } else if (player != null) {
            AndroidView(factory = { PlayerView(it).apply { player.bind(this) } },
                modifier = Modifier.fillMaxSize(), onRelease = { it.player = null })
        }
        if (active) {
            Box(Modifier.fillMaxSize().clickable(onClickLabel = "Toggle controls") { controls = !controls })
        } else {
            if (art != null) AirPlayBackdrop(art)
            val background = if (art != null) Modifier else Modifier.background(Brush.linearGradient(listOf(
                ink, LocalAccents.current.glass, LocalAccents.current.shadow)))
            Column(Modifier.fillMaxSize().then(background)
                .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
                if (art != null) AirPlayCover(art, 208.dp)
                else Emblem(if (air != null) icons.Airplay else icons.Cast, 96.dp, tint, ink)
                Text(if (air != null) "AirPlay" else "OpenChromecast",
                    style = MaterialTheme.typography.titleMedium, color = tint)
                Text(track?.title?.takeIf { audio } ?: name ?: if (failed == null) "Starting…" else "Unavailable",
                    style = MaterialTheme.typography.displayMedium, color = frost, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val guidance = when {
                    failed != null -> failed
                    name == null -> "Preparing the receiver"
                    audio -> track?.artist ?: if (track == null) "Playing audio · No track details from sender" else "Playing audio"
                    air != null -> "Choose $name in your music app’s AirPlay menu or use Screen Mirroring in Control Centre."
                    playing?.state in listOf("PLAYING", "PAUSED", "BUFFERING") ->
                        listOfNotNull(playing?.title, playing?.state?.lowercase()).joinToString(" · ")
                    else -> "Choose $name in a compatible Cast sender to play an HTTPS media link. Screen mirroring is unavailable."
                }
                Text(guidance, Modifier.widthIn(max = 500.dp), color = frost,
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Text(if (air != null) "No password required. Use trusted Wi-Fi only." else "Keep both devices on the same trusted Wi-Fi.", color = tint,
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                if (player != null && playing?.state in listOf("PLAYING", "PAUSED")) {
                    OutlinedButton({ player.toggle() }) { Text(if (playing?.state == "PLAYING") "Pause" else "Play") }
                }
                Button(exit, colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = ink)) { Text(if (shared) "Minimise" else "Stop receiving") }
            }
        }
        if (active && controls) {
            if (track != null) {
                Text(track.label, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp)
                    .background(Color.Black.copy(alpha = .72f), round).padding(16.dp), color = Color.White,
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Row(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (player != null && playing?.state in listOf("PLAYING", "PAUSED")) {
                    Button({ player.toggle() }, colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = ink)) {
                        Text(if (playing?.state == "PLAYING") "Pause" else "Play")
                    }
                }
                Button(exit, colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = ink)) { Text(if (shared) "Minimise" else "Stop receiving") }
            }
        }
    }
}
