package dev.homecentre

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.Dialog
import java.util.UUID

@Composable fun Sheets() {
    val h = hub
    val sheet = h.sheet ?: return
    if (sheet == Sheet.COOK) {
        h.selection?.recipe?.let { CookingView(it,close = { h.sheet = null }) }
        return
    }
    Dialog({ h.sheet = null }) {
        Surface(shape = round, color = colors.surfaceContainer.copy(.92f), contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.primary.copy(.20f)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val (title,icon) = sheet.heading()
                Title(title, icon) { IconButton({ h.sheet = null }) { Icon(icons.Close, "Close") } }
                key(sheet) { SheetContent(sheet) }
            }
        }
    }
}

internal fun Sheet.heading() = when (this) {
    Sheet.FIND -> "Find recipes" to icons.Search
    Sheet.RECIPE, Sheet.COOK -> "Import recipe" to icons.RestaurantMenu
    Sheet.FONTS -> "Typography" to icons.TextFields
    Sheet.LYRICS -> "Lyrics" to icons.Lyrics
    Sheet.CALENDARS -> "Calendars" to icons.CalendarMonth
    Sheet.EVENT -> "Event" to icons.Event
    Sheet.STYLE -> "Appearance" to icons.Palette
    Sheet.AIRPLAY -> "AirPlay" to icons.Airplay
    Sheet.CAST -> "Google Cast" to icons.Cast
    Sheet.WEATHER -> "Local weather" to icons.WbSunny
    Sheet.MUSIC -> "Playback" to icons.MusicNote
    Sheet.TIMER -> "Kitchen timer" to icons.Timer
    Sheet.HOME -> "Home Assistant" to icons.Hub
    Sheet.AGENT -> "Agent settings" to icons.AutoAwesome
    Sheet.PEOPLE -> "Profiles" to icons.People
    Sheet.SHARING -> "Shared features" to icons.Group
    Sheet.PAIR -> "Phone remote" to icons.QrCode2
    Sheet.READ -> "Saved item" to icons.Bookmark
    Sheet.CLIP -> "Save item" to icons.Edit
}

@Composable internal fun SheetContent(sheet: Sheet) {
    when (sheet) {
        Sheet.FIND -> RecipeFinder()
        Sheet.RECIPE -> RecipeImport()
        Sheet.COOK -> Unit
        Sheet.FONTS -> TypeSettings()
        Sheet.LYRICS -> LyricsPage()
        Sheet.CALENDARS -> CalendarSettings()
        Sheet.EVENT -> EventDetails()
        Sheet.STYLE -> Appearance()
        Sheet.WEATHER -> CityPicker()
        Sheet.AIRPLAY, Sheet.CAST -> ReceiverSetup(sheet)
        Sheet.MUSIC -> Playback()
        Sheet.TIMER -> TimerSettings()
        Sheet.HOME -> Connection(Provider.HOME)
        Sheet.AGENT -> Connection(Provider.AGENT)
        Sheet.PEOPLE -> People()
        Sheet.SHARING -> SharedFeatures()
        Sheet.PAIR -> Remote()
        Sheet.READ -> ReadClip()
        Sheet.CLIP -> EditClip()
    }
}

@Composable fun People() {
    val h = hub
    var faces by remember { mutableStateOf(false) }
    if (faces) {
        FacePanel { faces = false }
        return
    }
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    val members = h.profiles.members()
    Text("Each profile has its own saved items and colours. Anyone on this tablet can switch profiles.")
    Shortcut(icons.Group,"Shared features", { h.sheet = Sheet.SHARING }, "Stock lists, agents and Home Assistant")
    Shortcut(icons.Face, "Face recognition", { faces = true },
        if (members.any(h.storage::hasFace)) "Switch by face or manage your scan"
        else "Set up the front camera for offline switching")
    members.forEach { m ->
        Row(Modifier.fillMaxWidth().clip(round).clickable { h.switchTo(m.id) },
            verticalAlignment = Alignment.CenterVertically) {
            RadioButton(m == h.member, { h.switchTo(m.id) })
            Text(m.name)
        }
    }
    OutlinedTextField(name, { name = it.take(24) }, label = { Text("New profile name") }, singleLine = true)
    Button({
        val user = Member(UUID.randomUUID().toString(), name.trim())
        h.profiles.save(user)
        h.switchTo(user.id)
    }, enabled = name.isNotBlank() && members.none { it.name.equals(name.trim(), true) }) { Text("Create & switch") }
    if (members.size > 1) {
        if (deleting) {
            Text("Delete this profile, its items and connections? Shared links will stop.")
            TextButton({
                h.recognition.forget(h.member.id)
                h.profiles.remove(h.member.id)
                h.switchTo(h.profiles.active().id)
            }) {
                Text("Confirm deletion", color = colors.error)
            }
        } else TextButton({ deleting = true }) { Text("Remove ${h.member.name}", color = colors.error) }
    }
}

@Composable fun Connection(provider: Provider) {
    val h = hub
    val nav = cardActions
    val home = provider == Provider.HOME
    val member = h.member
    val store = h.storage
    val revision = if (home) h.homeRevision else h.agentRevision
    fun change(action: () -> Unit) {
        runCatching(action).onFailure {
            h.tell("Couldn't save the connection on this device.")
            return
        }
        if (home) {
            h.homeRevision++
            h.stopPairing()
            h.clearHome()
            h.sync()
            if (!nav.inline) { h.tab = Tab.HOME; h.showDevices = true }
        } else {
            h.agentRevision++
            h.clearAgent()
            if (!nav.inline) h.tab = Tab.AGENT
        }
        nav.back()
    }
    key(member.id, provider, revision) {
        val personal = store.hasPersonal(member, provider)
        val owner = store.sharedOwner(member, provider)
        val sharing = remember(h.sharingRevision) { store.sharing(member, provider) }
        val sources = h.profiles.members().filter { it.id != member.id && store.sharing(it, provider) }
        if (owner != null) {
            Text("Using ${owner.name}’s connection", style = MaterialTheme.typography.titleLarge)
            Text("Managed in ${owner.name}’s profile. Updates apply here.")
            OutlinedButton({ change { store.useShared(member, provider, null) } }) {
                Text(if (personal) "Return to my connection" else "Stop using shared connection")
            }
        }
        if (!sharing && sources.any { it != owner }) {
            Text("Shared connections", style = MaterialTheme.typography.titleMedium)
            Text(if (home) "Borrow another profile’s server."
                else "Borrow a key and model (uses their quota).")
            if (personal) Text("Your own connection stays saved.")
            sources.filter { it != owner }.forEach { source ->
                FilledTonalButton({ change { store.useShared(member, provider, source) } }) {
                    Text("Use ${source.name}’s connection")
                }
            }
            HorizontalDivider()
        }
        if (owner == null) {
            Text(if (personal) "Connected for ${member.name}. Save new details to replace."
                else "Set up for ${member.name}. Anyone selecting it can use it.")
            var shareNew by remember { mutableStateOf(false) }
            val explanation = if (home) "Shares this server and device access."
                else "Shares this key, model and quota."
            if (personal) {
                Text(if (sharing) "Changes apply to everyone linked." else explanation)
                OutlinedButton({
                    store.setSharing(member, provider, !sharing)
                    h.sharingRevision++
                }) { Text(if (sharing) "Stop sharing" else "Share with other profiles") }
            }
            ConnectionForm(provider, personal, beforeSave = {
                if (!personal) {
                    Toggle("Share with other profiles", shareNew) { shareNew = it }
                    if (shareNew) Text(explanation)
                }
            }) { account ->
                change {
                    h.accounts.bind(member, provider, account)
                    if (shareNew && account != null) store.setSharing(member, provider, true)
                }
            }
        }
    }
}

@Composable private fun AgentPicker(selected: AgentPreset, select: (AgentPreset) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Text("Provider", Modifier.weight(1f))
            Text(selected.label)
            Icon(icons.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            AgentPreset.entries.forEach { preset ->
                DropdownMenuItem({ Text(preset.label) }, { open = false; select(preset) },
                    trailingIcon = { if (selected == preset) Icon(icons.Check, null) })
            }
        }
    }
}

@Composable internal fun ConnectionForm(provider: Provider, linked: Boolean,
    beforeSave: @Composable () -> Unit = {}, applyAccount: (Account?) -> Unit) {
    val home = provider == Provider.HOME
    var preset by remember(provider) { mutableStateOf(AgentPreset.CUSTOM) }
    if (home) {
        Text("HTTPS URL and long-lived token for a dedicated user.")
    } else {
        AgentPicker(preset) { preset = it }
    }
    // Never carry a key over to another provider.
    var token by remember(provider, preset) { mutableStateOf("") }
    var model by remember(provider, preset) { mutableStateOf(preset.defaultModel) }
    var endpoint by remember(provider, preset) { mutableStateOf(preset.endpoint) }
    val customAgent = !home && preset == AgentPreset.CUSTOM
    if (home || customAgent) {
        if (customAgent) Text("Pick a provider or enter an HTTPS completions URL.")
        OutlinedTextField(endpoint, { endpoint = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(if (home) "Server URL" else "Chat endpoint") },
            placeholder = { Text(if (home) "https://home.example.org" else "https://host/v1/chat/completions") })
        if (endpoint.isNotEmpty() && !validEndpoint(endpoint)) Text("Enter an HTTPS address without a query or embedded login.", color = colors.error)
    } else {
        Text(endpoint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    if (!home) OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true)
    val keyLabel = when {
        home -> "Access token"
        customAgent -> "API key (optional)"
        else -> "API key"
    }
    OutlinedTextField(token, { token = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(keyLabel) }, visualTransformation = PasswordVisualTransformation())
    val canSave = validEndpoint(endpoint) && (home || model.isNotBlank()) && (customAgent || token.isNotBlank())
    beforeSave()
    Row {
        Button({ applyAccount(Account(endpoint, token, model.trim())) }, enabled = canSave) {
            Text("Save")
        }
        if (linked) TextButton({ applyAccount(null) }) { Text("Disconnect") }
    }
}

@Composable fun TimerSettings() {
    val h = hub
    val ctx = activity
    val nav = cardActions
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    TimerWheels(h.timers.duration) { duration ->
        h.startTimer(duration)
        nav.back()
    }
    if (!nav.inline) h.timers.entries.forEach { entry -> key(entry.id) { TimerRow(entry) } }
    if (!h.clock.notifications) {
        Text("Enable notifications for an alert when time is up.")
        TextButton({
            if (Build.VERSION.SDK_INT >= 33 && !ctx.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else ctx.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))
        }) { Text("Enable notifications") }
    }
    if (!h.clock.exact && Build.VERSION.SDK_INT >= 31) {
        Text("Allow exact alarms so alerts fire on time.")
        TextButton({ ctx.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }) { Text("Alarm permissions") }
    }
}

@Composable fun Playback() {
    val nav = cardActions
    val ctx = activity
    val h = hub
    val cast = Casting.session(false)?.player
    val air = Casting.session(true)?.air
    if (cast != null && cast.nowPlaying.collectAsState().value?.state in listOf("BUFFERING", "PLAYING", "PAUSED")) {
        Shortcut(icons.Stop, "Stop Cast playback", { cast.stop() })
    } else if (air != null && air.audioActive.collectAsState().value && !air.remote.available.collectAsState().value) {
        Text("Remote controls are unavailable. Use the AirPlay sender to control playback.")
    }
    val player = remember(h.now) { h.music.current() }
    if (player != null) {
        Text(player.song ?: "Now playing")
        Transport()
    }
    BackgroundOption()
    LyricsOption()
    Shortcut(icons.MusicNote, "Apple Music", ctx::apple, "Manage sign-in, lossless and Atmos in Apple Music")
    Text("Controls active media sessions. Notifications aren’t stored.")
    Shortcut(icons.GraphicEq, "Playback access", {
        ctx.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }, if (h.music.allowed) "Enabled" else "Off")
    Shortcut(icons.Airplay, "Receive AirPlay", { nav.open(Sheet.AIRPLAY) })
    Shortcut(icons.Cast, "Receive Google Cast", { nav.open(Sheet.CAST) })
    DlnaShortcut()
    Shortcut(icons.Cast, "FCast receiver", {
        val pkg = ctx.packageManager
        val intent = pkg.getLaunchIntentForPackage("com.futo.fcast.receiver.playstore")
            ?: pkg.getLaunchIntentForPackage("com.futo.fcast.receiver")
        if (intent != null) ctx.launch(intent) else ctx.open("https://play.google.com/store/apps/details?id=com.futo.fcast.receiver.playstore")
    }, "Open or install the separate receiver")
    Shortcut(icons.ScreenShare, "Cast tablet screen", { ctx.launch(Intent(Settings.ACTION_CAST_SETTINGS)) }, "Available on supported devices")
}

@Composable fun Remote() {
    val h = hub
    val url = h.pairing
    Text("Unencrypted HTTP — trusted Wi-Fi only. Anyone with the code can control playback and send text.")
    if (url == null) Button(h::startPairing) { Text("Start 10-minute session") }
    else {
        Image(remember(url) { qrCode(url).asImageBitmap() }, "Scan to open the phone remote",
            Modifier.fillMaxWidth().height(246.dp))
        Text("Scan on the same Wi-Fi. Ends when you leave or switch profiles.")
        Button(h::stopPairing) { Text("Stop sharing") }
        val lights = h.devices.filter { it.kind == "light" && it.available }
        if (lights.isNotEmpty()) {
            Text("Optionally allow this phone session to toggle one light.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                lights.forEach { light ->
                    FilterChip(h.sharedLight == light.id, {
                        h.sharedLight = if (h.sharedLight == light.id) null else light.id
                    }, { Text(light.label) })
                }
            }
        }
        TagWriter(url)
    }
}

@Composable fun EditClip() {
    val h = hub
    val nav = cardActions
    val original = nav.selection
    var title by rememberSaveable { mutableStateOf(original?.title.orEmpty()) }
    var body by rememberSaveable { mutableStateOf(original?.body.orEmpty()) }
    OutlinedTextField(title, { title = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
    OutlinedTextField(body, { body = it.take(16000) }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 9,
        label = { Text("Recipe, note or link") })
    Button({
        val savedBody = body.trim()
        val recipe = original?.takeIf { it.body.trim() == savedBody }?.recipe
        val savedTitle = title.trim().ifBlank { recipe?.name ?: savedBody.lineSequence().first().take(60) }
        val item = (original ?: Clip("", "")).copy(title = savedTitle,
            body = savedBody,recipe = recipe?.copy(name = savedTitle))
        nav.save(listOf(item) + h.clips.filterNot { it.id == item.id })
    }, enabled = body.isNotBlank() || original?.recipe != null && original.body.isBlank() && title.isNotBlank()) {
        Text("Save to ${h.member.name}")
    }
    WatchBilibiliClip(body)
}

@Composable fun ReadClip() {
    val h = hub
    val ctx = activity
    val nav = cardActions
    val clip = nav.selection ?: return
    var confirm by remember { mutableStateOf(false) }
    Text(clip.title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    if (clip.recipe != null) Button({ nav.open(Sheet.COOK,clip) }) { Text("Start cooking") }
    FilledTonalButton({ nav.open(Sheet.RECIPE,clip) }) {
        Text(if (clip.recipe == null) "Turn into recipe" else "Reimport recipe")
    }
    androidx.compose.foundation.text.selection.SelectionContainer { Text(clip.body, fontSize = 19.sp, lineHeight = 28.sp) }
    Regex("https?://[^\\s]+").find(clip.body)?.let { link ->
        Button({ ctx.open(link.value) }) { Text("Open link in browser") }
    }
    WatchBilibiliClip(clip.body)
    FlowRow {
        TextButton({ nav.open(Sheet.CLIP,clip) }) { Text("Edit") }
        TextButton({
            ctx.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, clip.body)
            }, "Share item"))
        }) { Text("Share") }
        TextButton({ if (confirm) nav.save(h.clips.filterNot { it.id == clip.id }) else confirm = true }) { Text(if (confirm) "Confirm delete" else "Delete", color = colors.error) }
    }
}

@Composable private fun WatchBilibiliClip(body: String) {
    val link = remember(body) { bilibiliLink(body) } ?: return
    val ctx = activity
    FilledTonalButton({ ctx.openBilibili(link) }) { Text("Watch in Home Centre") }
}
