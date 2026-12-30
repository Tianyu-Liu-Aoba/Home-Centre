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

@Composable fun SmartPage(showHeading: Boolean = true) {
    val h = hub
    var filter by remember { mutableStateOf("All") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(gap)) {
        if (showHeading) PageHeading("Smart devices", icons.Home)
        Devices()
        if (h.devices.isNotEmpty()) {
            val categories = mapOf("All" to "", "Lights" to "light", "Fans" to "fan",
                "Switches" to "switch", "Scenes" to "scene")
            val names = categories.keys.toList()
            SegmentRow(names,names.indexOf(filter)) { filter = names[it] }
            val matches = h.devices.filter { filter == "All" || it.kind == categories[filter] }
            if (matches.isEmpty()) Text("No devices in this group", color = frost)
            DeviceList(matches)
        }
    }
}

@Composable fun Devices() {
    val nav = cardActions
    val h = hub
    val connected = remember(h.member, h.homeRevision) { h.storage.connected(h.member, Provider.HOME) }
    if (!connected) {
        Glass(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(30.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Home Assistant", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    IconButton({ nav.open(Sheet.HOME) }) { Icon(icons.Settings,"Home Assistant settings") }
                }
                Text("Connect your home for ${h.member.name}. Your devices and scenes will appear here.", color = sky)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(icons.Lightbulb to "Lights", icons.Air to "Fans", icons.Power to "Switches",
                        icons.AutoAwesome to "Scenes").forEachIndexed { index, (icon, name) ->
                        val shade = listOf(peach, mint, sky, frost)[index]
                        Row(Modifier.background(shade.copy(.12f), round).padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Emblem(icon,36.dp,shade,ink)
                            Spacer(Modifier.width(10.dp))
                            Text(name)
                        }
                    }
                }
                Button({ nav.open(Sheet.HOME) }, colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = ink)) {
                    Text("Connect Home Assistant")
                }
            }
        }
        return
    }
    Tile {
        Title("Home Assistant", icons.Hub) {
            IconButton({ h.sync() }, enabled = !h.busy) { Icon(icons.Refresh, "Refresh") }
            IconButton({ nav.open(Sheet.HOME) }) { Icon(icons.Settings,"Home Assistant settings") }
        }
        if (h.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(h.status.ifEmpty { if (h.busy) "Syncing devices…" else "${h.devices.size} devices and scenes" })
    }
}

@Composable fun DeviceList(items: List<Device>) {
    val h = hub
    items.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            pair.forEach { item ->
                val on = item.state == "on"
                Tile(Modifier.weight(1f), if (on) colors.tertiaryContainer else colors.surfaceContainerLow,
                    if (!item.available || h.busy || h.status.isNotEmpty()) null else ({ h.sync(item) })) {
                    Emblem(when (item.kind) {
                        "fan" -> icons.Air
                        "switch" -> icons.Power
                        "scene" -> icons.AutoAwesome
                        else -> icons.Lightbulb
                    }, 46.dp)
                    Text(item.label, fontWeight = FontWeight.SemiBold.adjusted())
                    Text(if (h.status.isNotEmpty()) "Refresh to reconnect" else if (item.kind == "scene" && item.available) "Run scene"
                        else item.state.replaceFirstChar { it.uppercase() })
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable fun Saved() {
    val nav = cardActions
    val h = hub
    Tile(color = colors.tertiaryContainer) {
        Title("Recipes & notes", icons.MenuBook)
        Text("Keep recipes, links and notes for ${h.member.name}. You can also share text from another app.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ nav.open(Sheet.CLIP) }) { Text("Add item") }
            FilledTonalButton({ nav.open(Sheet.FIND) }) { Text("Find recipes") }
            FilledTonalButton({ nav.open(Sheet.RECIPE) }) { Text("Import recipe") }
            TextButton({ nav.open(Sheet.PAIR) }) { Text("Send from phone") }
        }
    }
    h.clips.forEach { item ->
        Tile(click = { nav.open(Sheet.READ,item) }) {
            Title(item.title, icons.Bookmark)
            val recipe = item.recipe
            if (recipe == null) Text(item.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
            else {
                Text(listOf(recipe.details, "${recipe.steps.size} steps").filter { it.isNotBlank() }.joinToString("   ·   "))
                Button({ nav.open(Sheet.COOK,item) }) { Text("Start cooking") }
            }
        }
    }
}

@Composable fun Agent() {
    val nav = cardActions
    val h = hub
    // SharedPreferences isn't observable by Compose. Refresh after a connection change.
    val connected = remember(h.member, h.agentRevision) { h.storage.connected(h.member, Provider.AGENT) }
    Tile {
        Title("Ask an agent", icons.AutoAwesome) {
            IconButton({ nav.open(Sheet.AGENT) }) { Icon(icons.Settings,"Agent settings") }
        }
        TextButton({ nav.open(Sheet.FIND) }) { Text("Find recipes") }
        if (!connected) {
            Text("Choose a provider like OpenAI, Claude, Gemini or DeepSeek, or connect your own server.")
            Button({ nav.open(Sheet.AGENT) }) { Text("Connect agent") }
        } else {
            Text("Your agent receives recent turns in this chat. Clear starts a new conversation.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(h.prompt, { h.prompt = it.take(8000) }, Modifier.fillMaxWidth(),
                enabled = !h.asking, minLines = 2, maxLines = 6, label = { Text("Question") }, shape = RoundedCornerShape(20.dp),
                trailingIcon = { VoiceInput("Ask your agent", !h.asking) {
                    h.prompt = (h.prompt.trimEnd() + " " + it).trim().take(8000)
                } })
            Row {
                Button(h::ask, enabled = h.prompt.isNotBlank() && !h.asking) { Text("Send") }
                TextButton(h::clearAgent) { Text(if (h.asking) "Cancel" else "Clear") }
            }
            if (h.asking) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (h.chatFailed) {
        Tile { Text(h.reply, color = colors.error) }
    }
    h.conversation.asReversed().forEach { turn ->
        Tile(color = colors.primaryContainer) {
            Text(turn.question, fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.text.selection.SelectionContainer { Text(turn.answer) }
            FilledTonalButton({ nav.open(Sheet.CLIP,Clip("",turn.answer.take(16000))) }) { Text("Save as note") }
        }
    }
}

@Composable fun Preferences() {
    val h = hub
    val ctx = activity
    Tile {
        Title("Personalise", icons.Palette)
        Shortcut(icons.TextFields, "Typography", { h.sheet = Sheet.FONTS })
        Shortcut(icons.Wallpaper, "Clock and wallpaper", { h.sheet = Sheet.STYLE })
        Shortcut(icons.AccountCircle, h.member.name, { h.sheet = Sheet.PEOPLE }, "Manage profiles")
        CardSettings()
        Toggle("Follow Android light and dark mode", h.followSystem) {
            h.followSystem = it
            h.storage.setting(h.member,"systemTheme",it)
        }
        if (Build.VERSION.SDK_INT >= 31) Toggle("Use Android system colours in dialogs", h.dynamic) {
            h.dynamic = it
            h.storage.setting(h.member,"dynamic",it)
        }
        Toggle("Keep screen on while open", h.awake) {
            h.awake = it
            h.storage.setting(h.member,"awake",it)
        }
        if (h.brightness >= 0) TextButton({ h.brightness = -1f }) { Text("Use system brightness") }
    }
    Tile {
        Title("Connections", icons.Link)
        Shortcut(icons.CalendarMonth, "Calendars", { h.sheet = Sheet.CALENDARS })
        Shortcut(icons.Home, "Home Assistant", { h.sheet = Sheet.HOME })
        Shortcut(icons.AutoAwesome, "Agent", { h.sheet = Sheet.AGENT })
        Shortcut(icons.MusicNote, "Playback & casting", { h.sheet = Sheet.MUSIC })
        Shortcut(icons.PhoneAndroid, "Phone remote", { h.sheet = Sheet.PAIR }, if (h.pairing == null) "Off" else "Sharing on Wi-Fi")
        Shortcut(icons.Timer, "Timer alerts", { h.sheet = Sheet.TIMER })
        Shortcut(icons.ManageAccounts, "Android users", { ctx.launch(Intent("android.settings.USER_SETTINGS")) },
            "Separate app logins on supported tablets")
    }
}
@Composable fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, change)
    }
}
