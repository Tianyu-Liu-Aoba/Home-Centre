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

@Composable fun Devices() {
    val h = hub
    val connected = h.storage.connected(h.member, Provider.HOME)
    Tile {
        Title("Home Assistant", icons.Hub) {
            if (connected) IconButton({ h.sync() }, enabled = !h.busy) { Icon(icons.Refresh, "Refresh") }
            IconButton({ h.sheet = Sheet.HOME }) { Icon(icons.Settings,"Home Assistant settings") }
        }
        if (!connected) {
            Text("Connect your home to control lights, fans and switches, or run a scene.")
            Button({ h.sheet = Sheet.HOME }) { Text("Connect Home Assistant") }
        } else {
            if (h.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(h.status.ifEmpty { if (h.busy) "Syncing devices…" else "${h.devices.size} devices and scenes" })
        }
    }
    DeviceList(h.devices)
}

@Composable fun DeviceList(items: List<Device>) {
    val h = hub
    items.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            pair.forEach { item ->
                val on = item.state == "on"
                Tile(Modifier.weight(1f), if (on) colors.tertiaryContainer else colors.surfaceContainerLow,
                    if (!item.available || h.busy || h.status.isNotEmpty()) null else ({ h.sync(item) })) {
                    Icon(when (item.kind) {
                        "fan" -> icons.Air
                        "switch" -> icons.Power
                        "scene" -> icons.AutoAwesome
                        else -> icons.Lightbulb
                    }, null)
                    Text(item.label, fontWeight = FontWeight.SemiBold)
                    Text(if (h.status.isNotEmpty()) "Refresh to reconnect" else if (item.kind == "scene" && item.available) "Run scene"
                        else item.state.replaceFirstChar { it.uppercase() })
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable fun Saved() {
    val h = hub
    Tile(color = colors.tertiaryContainer) {
        Title("Recipes & notes", icons.MenuBook)
        Text("Keep recipes, links and notes for ${h.member.name}. You can also share text from another app.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ h.selection = null; h.sheet = Sheet.CLIP }) { Text("Add item") }
            TextButton({ h.sheet = Sheet.PAIR }) { Text("Send from phone") }
        }
    }
    h.clips.forEach { item ->
        Tile(click = { h.selection = item; h.sheet = Sheet.READ }) {
            Title(item.title, icons.Bookmark)
            Text(item.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable fun Agent() {
    val h = hub
    val connected = h.storage.connected(h.member, Provider.AGENT)
    Tile {
        Title("Ask an agent", icons.AutoAwesome) {
            IconButton({ h.sheet = Sheet.AGENT }) { Icon(icons.Settings,"Agent settings") }
        }
        if (!connected) {
            Text("Connect a personal agent or a server that accepts chat completions. Only the question you submit is sent.")
            Button({ h.sheet = Sheet.AGENT }) { Text("Connect agent") }
        } else {
            OutlinedTextField(h.prompt, { h.prompt = it.take(8000) }, Modifier.fillMaxWidth(),
                enabled = !h.asking, minLines = 3, label = { Text("Question") }, shape = RoundedCornerShape(20.dp))
            Row {
                Button(h::ask, enabled = h.prompt.isNotBlank() && !h.asking) { Text("Send") }
                TextButton(h::clearAgent) { Text(if (h.asking) "Cancel" else "Clear") }
            }
            if (h.asking) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (h.reply.isNotBlank()) Tile(color = colors.primaryContainer) {
        androidx.compose.foundation.text.selection.SelectionContainer { Text(h.reply) }
        FilledTonalButton({ h.review(h.reply) }) { Text("Save as note") }
    }
}

@Composable fun Preferences() {
    val h = hub
    val ctx = activity
    Tile {
        Title("Personalise", icons.Palette)
        Shortcut(icons.Wallpaper, "Clock and wallpaper", { h.sheet = Sheet.STYLE })
        Shortcut(icons.AccountCircle, h.member.name, { h.sheet = Sheet.PEOPLE }, "Manage profiles")
        if (Build.VERSION.SDK_INT >= 31) Toggle("Use wallpaper colours", h.dynamic) {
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
