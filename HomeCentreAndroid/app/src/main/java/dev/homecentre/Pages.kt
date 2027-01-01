package dev.homecentre

import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.compose.LifecycleResumeEffect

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
        Text("Recipes, links and notes for ${h.member.name}. Supports Share.")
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

@Composable fun Preferences() {
    val h = hub
    val ctx = activity
    Tile {
        Title("Personalise", icons.Palette)
        Shortcut(icons.TextFields, "Typography", { h.sheet = Sheet.FONTS })
        Shortcut(icons.Wallpaper, "Clock and wallpaper", { h.sheet = Sheet.STYLE })
        Shortcut(icons.AccountCircle, h.member.name, { h.sheet = Sheet.PEOPLE }, "Manage profiles")
        DefaultHomeOption()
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
        Shortcut(icons.Timer, "Timer alerts", { h.sheet = Sheet.TIMER }, "Uses Android alarm volume")
        Shortcut(icons.ManageAccounts, "Android users", { ctx.launch(Intent("android.settings.USER_SETTINGS")) },
            "Separate app logins on supported tablets")
    }
}

@Composable private fun DefaultHomeOption() {
    val ctx = activity
    val role = remember(ctx) {
        if (Build.VERSION.SDK_INT >= 29)
            ctx.getSystemService(RoleManager::class.java)?.takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }
        else null
    }
    fun isDefault(): Boolean {
        if (Build.VERSION.SDK_INT >= 29 && role != null) return role.isRoleHeld(RoleManager.ROLE_HOME)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == ctx.packageName
    }
    var selected by remember(ctx) { mutableStateOf(isDefault()) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        selected = isDefault()
    }
    LifecycleResumeEffect(Unit) {
        selected = isDefault()
        onPauseOrDispose {}
    }
    Shortcut(icons.Home, "Default home app", {
        if (Build.VERSION.SDK_INT >= 29 && role != null && !selected) {
            runCatching { chooser.launch(role.createRequestRoleIntent(RoleManager.ROLE_HOME)) }
                .onFailure { ctx.launch(Intent(Settings.ACTION_HOME_SETTINGS)) }
        } else ctx.launch(Intent(Settings.ACTION_HOME_SETTINGS))
    }, if (selected) "Home Centre is your home app" else "Open Home Centre when you press Home")
}
@Composable fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, change)
    }
}
