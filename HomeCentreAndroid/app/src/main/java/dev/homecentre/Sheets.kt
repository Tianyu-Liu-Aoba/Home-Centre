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
    Dialog({ h.sheet = null }) {
        Surface(shape = round, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val (title, icon) = when (sheet) {
                    Sheet.STYLE -> "Appearance" to icons.Palette
                    Sheet.AIRPLAY -> "AirPlay" to icons.Airplay
                    Sheet.CAST -> "Google Cast" to icons.Cast
                    Sheet.WEATHER -> "Local weather" to icons.WbSunny
                    Sheet.MUSIC -> "Playback" to icons.MusicNote
                    Sheet.TIMER -> "Kitchen timer" to icons.Timer
                    Sheet.HOME -> "Home Assistant" to icons.Hub
                    Sheet.AGENT -> "Agent settings" to icons.AutoAwesome
                    Sheet.PEOPLE -> "Profiles" to icons.People
                    Sheet.PAIR -> "Phone remote" to icons.QrCode2
                    Sheet.READ -> "Saved item" to icons.Bookmark
                    Sheet.CLIP -> "Save item" to icons.Edit
                }
                Title(title, icon) { IconButton({ h.sheet = null }) { Icon(icons.Close, "Close") } }
                key(sheet) {
                    when (sheet) {
                        Sheet.STYLE -> Appearance()
                        Sheet.WEATHER -> CityPicker()
                        Sheet.AIRPLAY, Sheet.CAST -> ReceiverSetup(sheet)
                        Sheet.MUSIC -> Playback()
                        Sheet.TIMER -> TimerSettings()
                        Sheet.HOME -> Connection(Provider.HOME)
                        Sheet.AGENT -> Connection(Provider.AGENT)
                        Sheet.PEOPLE -> People()
                        Sheet.PAIR -> Remote()
                        Sheet.READ -> ReadClip()
                        Sheet.CLIP -> EditClip()
                    }
                }
            }
        }
    }
}

@Composable fun People() {
    val h = hub
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    val members = h.profiles.members()
    Text("Each profile has its own saved items, colours and connections. Everyone using this tablet can switch profiles. Playback and the timer are shared.")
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
            Text("Delete this profile, including saved content and connections?")
            TextButton({ h.profiles.remove(h.member.id); h.switchTo(h.profiles.active().id) }) {
                Text("Confirm deletion", color = colors.error)
            }
        } else TextButton({ deleting = true }) { Text("Remove ${h.member.name}", color = colors.error) }
    }
}

@Composable fun Connection(provider: Provider) {
    val h = hub
    val home = provider == Provider.HOME
    var endpoint by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    val linked = h.storage.connected(h.member, provider)
    Text(if (linked) "Connected for ${h.member.name}. Enter new details to replace this connection."
        else "Set up for ${h.member.name}. Anyone who switches to this profile can use this connection.")
    Text(if (home) "Use your HTTPS server address and a long-lived access token for a dedicated home user."
        else "Use a full HTTPS chat completions endpoint, including the path, and your model name.")
    OutlinedTextField(endpoint, { endpoint = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(if (home) "Server URL" else "Chat endpoint") },
        placeholder = { Text(if (home) "https://home.example.org" else "https://host/v1/chat/completions") })
    if (endpoint.isNotEmpty() && !validEndpoint(endpoint)) Text("Enter an HTTPS address without a query or embedded login.", color = colors.error)
    if (!home) OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true)
    OutlinedTextField(token, { token = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(if (home) "Access token" else "API key (optional)") }, visualTransformation = PasswordVisualTransformation())
    fun applyAccount(account: Account?) {
        runCatching { h.accounts.bind(h.member, provider, account) }.onFailure {
            h.tell("Couldn't save the connection on this device.")
            return
        }
        if (home) { h.clearHome(); h.sync(); h.tab = Tab.DEVICES }
        else { h.clearAgent(); h.tab = Tab.AGENT }
        h.sheet = null
    }
    Row {
        Button({ applyAccount(Account(endpoint, token, model.trim())) },
            enabled = validEndpoint(endpoint) && if (home) token.isNotBlank() else model.isNotBlank()) {
            Text("Save")
        }
        if (linked) TextButton({ applyAccount(null) }) { Text("Disconnect") }
    }
}

@Composable fun TimerSettings() {
    val h = hub
    val ctx = activity
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val now = h.now
    val t = h.timer
    var input by remember { mutableStateOf("") }
    Text(t.display(now), fontSize = 54.sp, fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(1, 5, 10, 15, 30).forEach { minutes ->
            FilterChip(t.duration == minutes*60000L, { h.schedule(Countdown(minutes*60000L)) }, { Text("${minutes}m") })
        }
    }
    OutlinedTextField(input, { input = it.filter(Char::isDigit).take(3) }, label = { Text("Custom minutes") }, singleLine = true)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({
            val new = input.toLongOrNull()?.takeIf { it > 0 }?.let { Countdown(it*60000L) } ?: t
            h.schedule(new.toggle(System.currentTimeMillis()))
            input = ""
        }, enabled = input.isEmpty() || (input.toIntOrNull() ?: 0) > 0) {
            Text(when { input.isNotEmpty() -> "Start new"; t.running(now) -> "Pause"; else -> "Start" })
        }
        TextButton({ h.schedule(Countdown(t.duration)); input = "" }) { Text("Reset") }
    }
    if (!h.clock.notifications) {
        Text("Enable notifications for an alert when time is up.")
        TextButton({
            if (Build.VERSION.SDK_INT >= 33 && !ctx.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else ctx.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))
        }) { Text("Enable notifications") }
    }
    if (!h.clock.exact && Build.VERSION.SDK_INT >= 31) {
        Text("Android may delay background alerts. Allow exact alarms before starting the timer.")
        TextButton({ ctx.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }) { Text("Alarm permissions") }
    }
}

@Composable fun Playback() {
    val ctx = activity
    val h = hub
    val player = remember(h.now) { h.music.current() }
    if (player != null) {
        Text(player.song ?: "Now playing")
        Transport()
    }
    Shortcut(icons.MusicNote, "Apple Music", ctx::apple, "Manage sign-in, lossless and Atmos in Apple Music")
    Text("Android notification access lets Home Centre control active media sessions. Home Centre does not store notifications.")
    Shortcut(icons.GraphicEq, "Playback access", {
        ctx.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }, if (h.music.allowed) "Enabled" else "Off")
    Shortcut(icons.Airplay, "Receive AirPlay", { h.sheet = Sheet.AIRPLAY })
    Shortcut(icons.Cast, "Receive Google Cast", { h.sheet = Sheet.CAST })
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
    Text("Anyone with the code can control playback and send text for your review. Use only on trusted Wi-Fi. The connection is unencrypted.")
    if (url == null) Button(h::startPairing) { Text("Start 10-minute session") }
    else {
        Image(remember(url) { qrCode(url).asImageBitmap() }, "Scan to open the phone remote",
            Modifier.fillMaxWidth().height(246.dp))
        Text("Scan with a phone on the same Wi-Fi. Leaving Home Centre or switching profiles ends sharing.")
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
    val original = h.selection
    var title by remember { mutableStateOf(original?.title.orEmpty()) }
    var body by remember { mutableStateOf(original?.body.orEmpty()) }
    OutlinedTextField(title, { title = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
    OutlinedTextField(body, { body = it.take(16000) }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 9,
        label = { Text("Recipe, note or link") })
    Button({
        val item = (original ?: Clip("", "")).copy(title = title.trim().ifBlank { body.trim().lineSequence().first().take(60) }, body = body.trim())
        h.save(listOf(item) + h.clips.filterNot { it.id == item.id })
    }, enabled = body.isNotBlank()) { Text("Save to ${h.member.name}") }
}

@Composable fun ReadClip() {
    val h = hub
    val ctx = activity
    val clip = h.selection ?: return
    var confirm by remember { mutableStateOf(false) }
    Text(clip.title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    androidx.compose.foundation.text.selection.SelectionContainer { Text(clip.body, fontSize = 19.sp, lineHeight = 28.sp) }
    Regex("https?://[^\\s]+").find(clip.body)?.let { link ->
        Button({ ctx.open(link.value) }) { Text("Open link in browser") }
    }
    FlowRow {
        TextButton({ h.sheet = Sheet.CLIP }) { Text("Edit") }
        TextButton({
            ctx.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, clip.body)
            }, "Share item"))
        }) { Text("Share") }
        TextButton({ if (confirm) h.save(h.clips - clip) else confirm = true }) { Text(if (confirm) "Confirm delete" else "Delete", color = colors.error) }
    }
}
