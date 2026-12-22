package dev.homecentre

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicReference

enum class Tab(val title: String) { HOME("Home"), DEVICES("Control centre"), SAVED("Saved"), AGENT("Agent"), SETTINGS("Settings") }
enum class Sheet { PEOPLE, TIMER, MUSIC, PAIR, HOME, AGENT, CLIP, READ, STYLE, AIRPLAY, CAST, WEATHER }

val LocalHub = staticCompositionLocalOf<Hub> { error("Missing hub") }
val hub: Hub @Composable get() = LocalHub.current
val activity: MainActivity @Composable get() = androidx.activity.compose.LocalActivity.current as MainActivity

class MainActivity : ComponentActivity() {
    private val state: Hub by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.action == Intent.ACTION_SEND) {
            state.review(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty())
        }
        setContent { CompositionLocalProvider(LocalHub provides state) { Dashboard() } }
    }
    override fun onStop() {
        state.stopPairing()
        super.onStop()
    }
    fun launch(target: Intent) {
        runCatching { startActivity(target) }.onFailure { state.tell("This action isn't available on this tablet.") }
    }
    fun open(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme in listOf("https", "http") && !uri.host.isNullOrBlank()) launch(Intent(Intent.ACTION_VIEW, uri))
    }
    fun apple() = launch(packageManager.getLaunchIntentForPackage("com.apple.android.music")
        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.apple.android.music")))
}

class Hub(private val app: Application) : AndroidViewModel(app) {
    val storage = Household(app)
    val profiles: ProfilePort = storage
    val accounts: AccountPort = storage
    var member by mutableStateOf(profiles.active())
    var clips by mutableStateOf(storage.clips(member))
    var selection by mutableStateOf<Clip?>(null)
    var tab by mutableStateOf(Tab.HOME)
    var sheet by mutableStateOf<Sheet?>(null)
    var awake by mutableStateOf(storage.setting(member,"awake"))
    var dynamic by mutableStateOf(storage.setting(member,"dynamic"))
    var brightness by mutableFloatStateOf(-1f)
    val clock = KitchenTimer(app)
    var timer by mutableStateOf(clock.read())
    var wallpaper by mutableStateOf(storage.value(member, "wallpaper"))
    var analogue by mutableStateOf(storage.setting(member, "analogue"))
    var city by mutableStateOf(storage.value(member, "city"))
    val music = Music(app)
    var now by mutableLongStateOf(System.currentTimeMillis())
    var volume by mutableFloatStateOf(music.volume)
    var devices by mutableStateOf(emptyList<Device>())
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)
    var prompt by mutableStateOf("")
    var reply by mutableStateOf("")
    var asking by mutableStateOf(false)
    private var homeJob: Job? = null
    private var chatJob: Job? = null
    private val session = AtomicReference<PhoneSession?>()
    var pairing by mutableStateOf<String?>(null)
    var sharedLight by mutableStateOf<String?>(null)
    private var pairingJob: Job? = null

    fun tell(message: String) = Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    fun switchTo(id: String) {
        stopPairing()
        profiles.select(id)
        member = profiles.active()
        clips = storage.clips(member)
        wallpaper = storage.value(member, "wallpaper")
        analogue = storage.setting(member, "analogue")
        city = storage.value(member, "city")
        selection = null
        sheet = null
        tab = Tab.HOME
        awake = storage.setting(member,"awake")
        dynamic = storage.setting(member,"dynamic")
        brightness = -1f
        clearAgent()
        clearHome()
    }
    fun clearAgent() {
        chatJob?.cancel()
        asking = false
        prompt = ""
        reply = ""
    }
    fun clearHome() {
        homeJob?.cancel()
        busy = false
        status = ""
        devices = emptyList()
    }
    fun tick() {
        now = System.currentTimeMillis()
        volume = music.volume
        if (session.get()?.active == false) stopPairing()
    }
    fun schedule(value: Countdown) {
        clock.set(value)
        timer = value
    }
    fun review(text: String) {
        if (text.isBlank()) return
        selection = Clip("", text.take(16000))
        sheet = Sheet.CLIP
    }
    fun save(items: List<Clip>) {
        storage.store(member, items)
        clips = items
        selection = null
        tab = Tab.SAVED
        sheet = null
    }
    fun sync(item: Device? = null) {
        if (busy || !storage.connected(member, Provider.HOME)) return
        val user = member
        busy = true
        homeJob = viewModelScope.launch {
            try {
                devices = withContext(Dispatchers.IO) {
                    val service: HomePort = HomeAssistant(requireNotNull(accounts.account(user, Provider.HOME)))
                    if (item != null) service.activate(item)
                    service.devices()
                }
                status = if (devices.isEmpty()) "No lights, fans, switches or scenes found." else ""
            } catch (e: Exception) {
                ensureActive()
                status = e.summary()
            } finally { if (isActive) busy = false }
        }
    }
    fun ask() {
        val text = prompt.trim()
        if (asking || text.isBlank()) return
        val user = member
        asking = true
        reply = ""
        chatJob = viewModelScope.launch {
            try {
                reply = withContext(Dispatchers.IO) {
                    val agent: AgentPort = ChatAgent(requireNotNull(accounts.account(user, Provider.AGENT)))
                    agent.ask(text)
                }
            } catch (e: Exception) {
                ensureActive()
                reply = e.summary()
            } finally { if (isActive) asking = false }
        }
    }
    fun startPairing() {
        stopPairing()
        val address = wifiAddress(app) ?: return tell("Connect to a private Wi-Fi network first.")
        pairingJob = viewModelScope.launch {
            var server: PhoneSession? = null
            try {
                withContext(Dispatchers.IO) {
                    val page = app.assets.open("phone.html").use { it.readBytes() }
                    server = PhoneSession(address, page) { action, data ->
                        runBlocking(Dispatchers.Main) {
                            if (session.get() !== server || server?.active != true) false
                            else if (action == "light") {
                                val light = devices.find { it.id == sharedLight && it.kind == "light" && it.available }
                                if (light == null || busy || status.isNotEmpty()) false
                                else { sync(light); true }
                            } else if (action == "send") {
                                if (sheet !in listOf(null, Sheet.PAIR) || data.isBlank()) false
                                else { review(data); true }
                            } else runCatching { music.command(action) }.getOrDefault(false)
                        }
                    }
                }
                session.set(server)
                pairing = server?.url
            } catch (e: Exception) {
                server?.close()
                ensureActive()
                tell("Couldn't start the phone remote.")
            }
        }
    }
    fun stopPairing() {
        pairingJob?.cancel()
        session.getAndSet(null)?.close()
        pairing = null
        sharedLight = null
    }
    override fun onCleared() = stopPairing()
}
