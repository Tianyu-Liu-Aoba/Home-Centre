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

enum class Tab(val title: String) { HOME("Home"), DEVICES("Control centre"), SAVED("Saved"), AGENT("Agent"), SETTINGS("Settings"), MARKET("Plugin marketplace"), STOCK("Household stock") }
enum class Sheet { PEOPLE, SHARING, TIMER, MUSIC, PAIR, HOME, AGENT, CLIP, READ, STYLE, AIRPLAY, CAST, WEATHER, CALENDARS, EVENT, FONTS, LYRICS, RECIPE, COOK, FIND }

val LocalHub = staticCompositionLocalOf<Hub> { error("Missing hub") }
val hub: Hub @Composable get() = LocalHub.current
val activity: MainActivity @Composable get() = androidx.activity.compose.LocalActivity.current as MainActivity

class MainActivity : ComponentActivity() {
    private val state: Hub by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Casting.restore(this)
        if (savedInstanceState == null) handleLaunch(intent)
        setContent { CompositionLocalProvider(LocalHub provides state) { Dashboard() } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunch(intent)
    }
    private fun handleLaunch(intent: Intent) {
        when {
            intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME) -> state.showHome()
            intent.action == Intent.ACTION_SEND ->
                state.review(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty())
            intent.action == STOCK_ACTION -> handleStock(intent)
        }
    }
    private fun handleStock(intent: Intent) {
        val uri = intent.data ?: return
        if (uri.scheme != "homecentre" || uri.host != "stock" || uri.pathSegments.size != 2) return
        val (profile, id) = uri.pathSegments
        val plugin = state.plugins.find(id)?.takeIf { it.stock }
        val owner = plugin?.let { state.plugins.stock(it).owner.id }
        if (plugin != null && profile == owner) state.openStock(plugin)
        else state.tell("Switch to the profile that received this alert.")
    }
    override fun onStop() {
        if (!isChangingConfigurations) state.stopPairing()
        super.onStop()
    }
    override fun onUserInteraction() {
        super.onUserInteraction()
        state.pauseFaceChecks()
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
    val recognition = RecognitionPorts()
    internal val faceEngine by lazy { FaceEngine(app.assets) }
    internal var faceKeepAwake by mutableStateOf(false)
    internal var faceDashboardVisible by mutableStateOf(false)
    internal var faceStatus by mutableStateOf<FaceStatus?>(null)
    internal var facePauseUntil = 0L
        private set
    internal fun pauseFaceChecks() {
        facePauseUntil = maxOf(facePauseUntil, android.os.SystemClock.elapsedRealtime() + 1_500)
    }
    val profiles: ProfilePort = storage
    val accounts: AccountPort = storage
    var member by mutableStateOf(profiles.active())
    internal var profileSwitches by mutableIntStateOf(0)
        private set
    var fonts by mutableStateOf(storage.typeSettings(member))
    var lyrics by mutableStateOf(storage.setting(member,"lyrics"))
    val lyricCache = android.util.LruCache<SongKey, LyricSheet>(10)
    var agenda by mutableStateOf(Agenda(storage, member, viewModelScope))
    var clips by mutableStateOf(storage.clips(member))
    var selection by mutableStateOf<Clip?>(null)
    var showDevices by mutableStateOf(false)
    var tab by mutableStateOf(Tab.HOME)
    internal var homeRequest by mutableIntStateOf(0)
        private set
    internal fun showHome() {
        showDevices = false
        pluginDialog = false
        sheet = null
        tab = Tab.HOME
        homeRequest++
    }
    internal var stockId by mutableStateOf<String?>(null)
    internal fun openStock(plugin: Plugin) {
        stockId = plugin.id
        sheet = null
        tab = Tab.STOCK
    }
    var pluginDialog by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    var cookingCards by mutableIntStateOf(0)
    var awake by mutableStateOf(storage.setting(member,"awake"))
    var followSystem by mutableStateOf(storage.setting(member,"systemTheme"))
    var dynamic by mutableStateOf(storage.setting(member,"dynamic"))
    var brightness by mutableFloatStateOf(-1f)
    internal val clock = KitchenTimer(app)
    internal var timers by mutableStateOf(clock.read())
    val timer get() = timers.primary(now)?.countdown ?: Countdown(timers.duration)
    var wallpaper by mutableStateOf(storage.value(member, "wallpaper"))
    var accent by mutableIntStateOf(storage.value(member,"accent").toIntOrNull() ?: 3)
    internal var plugins by mutableStateOf(PluginLibrary(storage,member))
    internal var layout by mutableStateOf(plugins.layout())
    var focusMode by mutableStateOf(storage.setting(member, "focusMode"))
        private set
    fun useFocusMode(enabled: Boolean) {
        focusMode = enabled
        storage.setting(member, "focusMode", enabled)
    }
    internal fun tileTitle(tile: TileId) = plugins.find(tile.pluginId)?.name ?: tile.title
    internal fun saveLayout(value: CardLayout) {
        layout = value
        storage.value(member, "cards", value.encode())
    }
    internal var scheme by mutableStateOf(readScheme(storage.value(member, "scheme")))
    fun chooseAccent(index: Int) {
        accent = index
        storage.value(member, "accent", index.toString())
    }
    var adaptive by mutableStateOf(!storage.setting(member, "fixedCards"))
    var showNotices by mutableStateOf(storage.setting(member, "showNotices"))
    var analogue by mutableStateOf(storage.setting(member, "analogue"))
    var city by mutableStateOf(storage.value(member, "city"))
    val music = Music(app)
    var now by mutableLongStateOf(System.currentTimeMillis())
    var volume by mutableFloatStateOf(music.volume)
    var devices by mutableStateOf(emptyList<Device>())
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)
    var prompt by mutableStateOf("")
    internal var agentRevision by mutableIntStateOf(0)
    internal var homeRevision by mutableIntStateOf(0)
    internal var sharingRevision by mutableIntStateOf(0)
    internal var conversation by mutableStateOf(emptyList<ChatTurn>())
        private set
    var reply by mutableStateOf("")
    internal var chatFailed by mutableStateOf(false)
        private set
    var asking by mutableStateOf(false)
    private var homeJob: Job? = null
    private var chatJob: Job? = null
    private val session = AtomicReference<PhoneSession?>()
    var pairing by mutableStateOf<String?>(null)
    var sharedLight by mutableStateOf<String?>(null)
    private var pairingJob: Job? = null

    fun tell(message: String) = Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    fun switchTo(id: String, automatic: Boolean = false) {
        val previous = member.id
        facePauseUntil = android.os.SystemClock.elapsedRealtime() + if (automatic) 2_000 else 3_000
        stopPairing()
        profiles.select(id)
        agenda.cancel()
        member = profiles.active()
        if (member.id != previous) profileSwitches++
        fonts = storage.typeSettings(member)
        lyrics = storage.setting(member,"lyrics")
        lyricCache.evictAll()
        agenda = Agenda(storage, member, viewModelScope)
        clips = storage.clips(member)
        wallpaper = storage.value(member, "wallpaper")
        accent = storage.value(member,"accent").toIntOrNull() ?: 3
        plugins = PluginLibrary(storage,member)
        layout = plugins.layout()
        focusMode = storage.setting(member, "focusMode")
        scheme = readScheme(storage.value(member, "scheme"))
        adaptive = !storage.setting(member, "fixedCards")
        showNotices = storage.setting(member, "showNotices")
        analogue = storage.setting(member, "analogue")
        city = storage.value(member, "city")
        selection = null
        sheet = null
        pluginDialog = false
        stockId = null
        followSystem = storage.setting(member,"systemTheme")
        tab = Tab.HOME
        awake = storage.setting(member,"awake")
        dynamic = storage.setting(member,"dynamic")
        brightness = -1f
        clearAgent()
        clearHome()
    }
    fun clearAgent() {
        cancelAgentReply()
        conversation = emptyList()
        prompt = ""
        reply = ""
        chatFailed = false
    }
    internal fun cancelAgentReply() {
        chatJob?.cancel()
        chatJob = null
        asking = false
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
    fun startTimer(duration: Long): String {
        val board = timers.start(duration, System.currentTimeMillis())
        updateTimers(board)
        return board.entries.last().id
    }
    fun toggleTimer(id: String) = updateTimers(timers.toggle(id, System.currentTimeMillis()))
    fun removeTimer(id: String) = updateTimers(timers.remove(id))
    private fun updateTimers(value: TimerBoard) {
        clock.set(value)
        timers = value
        now = System.currentTimeMillis()
    }
    fun review(text: String) {
        if (text.isBlank()) return
        selection = Clip("", text.take(16000))
        sheet = Sheet.CLIP
    }
    internal fun storeClips(items: List<Clip>) {
        storage.store(member, items)
        clips = items
    }
    fun save(items: List<Clip>) {
        storeClips(items)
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
        val previous = conversation
        asking = true
        reply = ""
        chatFailed = false
        chatJob = viewModelScope.launch {
            try {
                reply = withContext(Dispatchers.IO) {
                    val agent = ChatAgent(requireNotNull(accounts.account(user, Provider.AGENT)))
                    agent.chat(text, previous)
                }
                conversation = (previous + ChatTurn(text, reply)).takeLast(8)
                prompt = ""
            } catch (e: Exception) {
                ensureActive()
                chatFailed = true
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
