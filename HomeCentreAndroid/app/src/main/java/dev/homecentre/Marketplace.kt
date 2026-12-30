package dev.homecentre

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.*

private const val TEMPLATE = """{
  "api": 1,
  "id": "family.my_tile",
  "name": "Reading goals",
  "author": "Family",
  "version": 1,
  "description": "Count books and plan the next read.",
  "blocks": [
    {"type":"counter", "key":"books", "label":"Books read", "max":12},
    {"type":"check", "key":"next", "label":"Pick the next book"}
  ]
}"""

@Composable internal fun Marketplace() {
    val h = hub
    val nav = cardActions
    val library = h.plugins
    val ctx = activity
    val scope = rememberCoroutineScope()
    val catalog = remember {
        ctx.assets.list("plugins").orEmpty().sorted().map {
            PluginFormat.parse(readPlugin(ctx.assets.open("plugins/$it")))
        }.sortedByDescending { it.stock }
    }
    var installed by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<Plugin?>(null) }
    var removing by remember { mutableStateOf<Plugin?>(null) }
    var export by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    val modal = draft != null || review != null || removing != null
    if (!nav.inline) DisposableEffect(modal) {
        h.pluginDialog = modal
        onDispose { h.pluginDialog = false }
    }
    fun preview(source: String) {
        error = null
        try { review = PluginFormat.parse(source) }
        catch (e: PluginProblem) { error = e.message }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            reading = true
            error = null
            try {
                val source = withContext(Dispatchers.IO) {
                    readPlugin(requireNotNull(ctx.contentResolver.openInputStream(uri)))
                }
                preview(source)
            } catch (e: PluginProblem) { error = e.message }
            catch (_: Exception) { error = "Couldn’t read this file. Choose a UTF-8 JSON plugin." }
            finally { reading = false }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val source = export
        export = null
        if (uri != null && source != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use { it.write(source.toByteArray()) }
                }.isSuccess
            }
            h.tell(if (ok) "Plugin exported" else "Couldn’t write the plugin file")
        }
    }

    if (!modal || !nav.inline) {
        Glass(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val intro = @Composable {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Emblem(icons.Extension,56.dp,mint,ink)
                        Column(Modifier.weight(1f)) {
                            Text("Tiles for ${h.member.name}", fontFamily = headingFamily, fontSize = 23.sp)
                            Text("Try a starter or bring your own JSON plugin.", color = sky)
                        }
                    }
                }
                val actions = @Composable {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button({ open.launch(arrayOf("*/*")) }, enabled = !reading,
                            colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = ink)) {
                            Icon(icons.FileOpen,null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (reading) "Reading…" else "Import file")
                        }
                        FilledTonalButton({ error = null; draft = TEMPLATE }) {
                            Icon(icons.Code,null)
                            Spacer(Modifier.width(6.dp))
                            Text("Create plugin")
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 840.dp) Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { intro() }
                        actions()
                    } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        intro()
                        actions()
                    }
                }
                if (error != null && draft == null) Text(error.orEmpty(), color = peach)
            }
        }
        SegmentRow(listOf("Discover", "Installed (${library.installed.size})"), if (installed) 1 else 0) { installed = it == 1 }
        val plugins = if (installed) library.installed else catalog
        if (plugins.isEmpty()) Tile {
            Title("No plugins installed", icons.Extension)
            Text("Choose Discover to browse starter tiles, or import a JSON file.")
        }
        // The parent control page scrolls. Keep the grid bounded by the profile limit.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 800.dp) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                plugins.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { plugin ->
                            val present = library.find(plugin.id)
                            val visible = plugin.tile in h.layout.order
                            Tile(Modifier.weight(1f)) {
                                Title(plugin.name,plugin.icon)
                                Text("${plugin.author}  ·  v${plugin.version}", color = colors.primary)
                                Text(plugin.description)
                                if (installed) {
                                    if (plugin.stock) FilledTonalButton({ nav.stock(plugin) }) { Text("Manage stock") }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("On dashboard", Modifier.weight(1f))
                                        Switch(visible, { h.saveLayout(h.layout.withTile(plugin.tile,it)) })
                                        IconButton({ draft = plugin.source; error = null }) {
                                            Icon(icons.Edit, "Edit ${plugin.name}")
                                        }
                                        IconButton({ export = plugin.source; save.launch("${plugin.id}.json") }) {
                                            Icon(icons.IosShare, "Export ${plugin.name}")
                                        }
                                        IconButton({ removing = plugin }) {
                                            Icon(icons.DeleteOutline, "Uninstall ${plugin.name}")
                                        }
                                    }
                                } else {
                                    Button({ if (present == null || present.version < plugin.version) {
                                        error = null
                                        review = plugin
                                    } else installed = true }) {
                                        Text(when {
                                            present == null -> "Preview & install"
                                            present.version < plugin.version -> "Review update"
                                            else -> "Manage"
                                        })
                                    }
                                }
                            }
                        }
                        if (row.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    val plugin = review
    if (plugin != null) {
        val old = library.find(plugin.id)
        val issue = library.issue(plugin)
        var show by remember(plugin) { mutableStateOf(old == null || plugin.tile in h.layout.order) }
        MarketDialog(if (old == null) "Review plugin" else "Review update", icons.Extension, { review = null }) {
            Glass(Modifier.fillMaxWidth().height(260.dp)) { PluginTile(plugin, preview = true) }
            Text("${plugin.author}  ·  ${plugin.id}  ·  v${plugin.version}", color = colors.primary)
            Text(plugin.description)
            if (old != null) Text("Replaces ${old.name} by ${old.author} (v${old.version}). Matching state keys are kept.")
            if (plugin.stock) Text("Tracks supplies in this profile. You can turn alerts on or off for each item.")
            if (old?.stock == true && !plugin.stock) Text("This update deletes your stock list and alerts.", color = colors.error)
            val actions = plugin.blocks.filterIsInstance<Block.Action>()
            if (actions.isNotEmpty()) {
                Text("Opens only when tapped", style = MaterialTheme.typography.titleMedium)
                actions.forEach { Text("•  ${it.label} → ${it.target}") }
            }
            Text("Author details are self-declared. Install only files you trust. Preview changes are temporary.",
                style = MaterialTheme.typography.bodySmall)
            if (issue != null) Text(issue, color = colors.error)
            else {
                Toggle("Add to dashboard",show) { show = it }
                Button({
                    h.layout = library.install(plugin,h.layout,show)
                    installed = true
                    review = null
                    draft = null
                    if (plugin.stock) nav.stock(plugin) else h.tell(if (show) "Scroll down on Home to see ${plugin.name}" else "Installed for ${h.member.name}")
                }, Modifier.fillMaxWidth()) { Text(if (old == null) "Install" else "Update") }
            }
        }
    } else if (draft != null) {
        MarketDialog("Plugin editor", icons.Code, { draft = null; error = null }) {
            Text("Edit this example or paste your own JSON. Use a new ID for a copy, or increase version for an update.")
            OutlinedTextField(draft.orEmpty(), {
                if (it.length <= 32768) { draft = it; error = null }
                else error = "Maximum size is 32 KiB."
            }, Modifier.fillMaxWidth(), label = { Text("Plugin JSON") },
                minLines = 6, maxLines = 12, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            error?.let { Text(it, color = colors.error) }
            Row {
                TextButton({ draft = ""; error = null }) { Text("Clear") }
                Spacer(Modifier.weight(1f))
                Button({ preview(draft.orEmpty()) }) { Text("Preview") }
            }
        }
    }
    removing?.let { item ->
        if (nav.inline) {
            Text("Uninstall ${item.name} and remove its saved values?")
            Row {
                TextButton({ removing = null }) { Text("Cancel") }
                Button({ h.layout = library.uninstall(item,h.layout); removing = null }) { Text("Uninstall") }
            }
            return@let
        }
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Uninstall ${item.name}?") },
            text = { Text("This removes the tile and its saved values from ${h.member.name}’s profile.") },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
            confirmButton = { Button({
                h.layout = library.uninstall(item,h.layout)
                removing = null
            }) { Text("Uninstall") } })
    }
}

@Composable internal fun MarketDialog(title: String, icon: ImageVector, close: () -> Unit,
    body: @Composable ColumnScope.() -> Unit) {
    if (cardActions.inline) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title(title,icon) { IconButton(close) { Icon(icons.Close,"Close editor") } }
            body()
        }
        return
    }
    Dialog(close) {
        Surface(shape = round, color = colors.surfaceContainer, contentColor = colors.onSurface) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Title(title,icon) { IconButton(close) { Icon(icons.Close, "Close plugin dialog") } }
                body()
            }
        }
    }
}
