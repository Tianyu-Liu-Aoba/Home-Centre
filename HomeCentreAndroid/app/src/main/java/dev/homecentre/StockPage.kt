package dev.homecentre

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable private fun Badge(label: String, tint: Color) {
    Text(label, Modifier.background(tint, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp),
        style = MaterialTheme.typography.labelLarge, color = ink)
}

@Composable private fun Stepper(item: Supply, change: (Int) -> Unit) {
    Row(Modifier.background(frost.copy(.08f), CircleShape), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ change(-1) }, enabled = item.count > 0) {
            Icon(icons.Remove,"Decrease ${item.name}", tint = frost.copy(if (item.count > 0) 1f else .3f))
        }
        Text(item.count.toString(), fontSize = 24.sp, color = if (item.low) peach else frost,
            fontWeight = FontWeight.SemiBold.adjusted())
        IconButton({ change(1) },enabled = item.count < 99999) {
            Icon(icons.Add,"Increase ${item.name}", tint = frost.copy(if (item.count < 99999) 1f else .3f))
        }
    }
}

@Composable internal fun StockTile(plugin: Plugin, preview: Boolean) {
    val nav = cardActions
    val h = hub
    val book = if (preview) null else h.plugins.stock(plugin)
    var examples by remember { mutableStateOf(listOf(Supply("Kitchen rolls",2,2), Supply("Bin bags",8,3))) }
    val items = book?.items ?: examples
    val low = items.count { it.low }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().clip(CircleShape).clickable(enabled = !preview) { nav.stock(plugin) }
            .heightIn(min = 52.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Emblem(icons.Inventory2, 38.dp, sky, ink)
            Text(plugin.name, Modifier.weight(1f), fontFamily = headingFamily, fontSize = 21.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (low > 0) Badge("$low low", peach)
            if (!preview) Icon(icons.OpenInFull,"Manage stock",tint = sky)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items.isEmpty()) FilledTonalButton({ nav.stock(plugin) }) { Text("Set up supplies") }
            items.forEach { item ->
                Row(Modifier.fillMaxWidth().background(frost.copy(.07f), RoundedCornerShape(26.dp))
                    .padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (item.count == 0) "Out of stock" else if (item.low) "Running low" else "In stock",
                            style = MaterialTheme.typography.labelMedium, color = if (item.low) peach else mint)
                    }
                    Stepper(item) { delta ->
                        if (book != null) book.adjust(item.id,delta)
                        else examples = examples.map { if (it == item) it.copy(count = it.count + delta) else it }
                    }
                }
            }
        }
    }
}

@Composable internal fun StockPage(book: StockBook) {
    val h = hub
    val nav = cardActions
    var editing by rememberSaveable(book) { mutableStateOf<String?>(null) }
    var onlyLow by rememberSaveable(book) { mutableStateOf(false) }
    val items = book.items
    val low = items.filter { it.low }
    val visible = if (onlyLow) low else items
    if (cardActions.inline && editing != null) {
        SupplyEditor(book,items.find { it.id == editing }, { editing = null }) {
            onlyLow = false
            editing = null
        }
        return
    }
    Glass(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth().padding(22.dp), horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Emblem(icons.Inventory2, 72.dp, if (low.isEmpty()) mint else peach, ink)
            Column {
                Text(if (items.isEmpty()) "Start your list" else if (low.isEmpty()) "All stocked up"
                    else "${low.size} to restock", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold.adjusted())
                Text(if (items.isEmpty()) "Add kitchen rolls, bin bags or other essentials."
                    else "${items.size - low.size} in stock  ·  ${items.count { it.count == 0 }} empty", color = sky)
            }
            Spacer(Modifier.weight(1f))
            Button({ editing = "" }, Modifier.heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = sky, contentColor = ink)) {
                Icon(icons.Add,null)
                Spacer(Modifier.width(8.dp))
                Text("Add item")
            }
        }
    }
    StockPermission(book)
    TextButton({ nav.open(Sheet.SHARING) }) {
        Text(if (book.owner != h.member) "Shared by ${book.owner.name}" else "Share stock lists")
    }
    if (items.isNotEmpty()) {
        SegmentRow(listOf("All (${items.size})","Low stock (${low.size})"), if (onlyLow) 1 else 0) { onlyLow = it == 1 }
        if (visible.isEmpty()) Tile { Title("Nothing to restock",icons.CheckCircle) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val n = if (maxWidth >= 760.dp) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                visible.chunked(n).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { item ->
                            Glass(Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(item.name,Modifier.weight(1f),fontSize = 23.sp, fontWeight = FontWeight.SemiBold.adjusted())
                                        IconButton({ editing = item.id }) { Icon(icons.Edit, "Edit ${item.name}", tint = sky) }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                                        Badge(when { item.count == 0 -> "Out of stock"; item.low -> "Low stock"; else -> "In stock" },
                                            if (item.low) peach else mint)
                                        Spacer(Modifier.weight(1f))
                                        Stepper(item) { book.adjust(item.id,it) }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(if (item.alerts) icons.Notifications else icons.NotificationsOff,null,Modifier.size(20.dp),tint = sky)
                                        Text("Low at ${item.threshold} or fewer" + if (item.alerts) "" else "  ·  Alerts off", color = sky)
                                    }
                                }
                            }
                        }
                        if (row.size < n) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    editing?.let { id ->
        DisposableEffect(Unit) {
            h.pluginDialog = true
            onDispose { h.pluginDialog = false }
        }
        SupplyEditor(book, items.find { it.id == id }, { editing = null }) {
            onlyLow = false
            editing = null
        }
    }
}

@Composable private fun StockPermission(book: StockBook) {
    val ctx = activity
    var enabled by remember(book) { mutableStateOf(book.notificationsEnabled()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    fun refresh() {
        val allowed = book.notificationsEnabled()
        if (!enabled && allowed) book.notifyCurrent()
        enabled = allowed
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    LifecycleResumeEffect(book) {
        refresh()
        onPauseOrDispose { }
    }
    if (!enabled) Tile {
        Title("Notifications are off",icons.NotificationsOff)
        Text("Low counts still appear here. Allow notifications to get alerts on this tablet.")
        val prompt = !asked && Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        Button({
            if (prompt) {
                asked = true
                request.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else ctx.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))
        }) { Text(if (prompt) "Allow notifications" else "Notification settings") }
    }
}

@Composable private fun SupplyEditor(book: StockBook, item: Supply?, close: () -> Unit, saved: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(item?.name.orEmpty()) }
    var count by rememberSaveable { mutableStateOf(item?.count?.toString().orEmpty()) }
    var threshold by rememberSaveable { mutableStateOf(item?.threshold?.toString() ?: "2") }
    var alerts by rememberSaveable { mutableStateOf(item?.alerts ?: true) }
    var remove by rememberSaveable { mutableStateOf(false) }
    val duplicate = book.items.any { it.id != item?.id && it.name.equals(name.trim(),true) }
    val qty = count.toIntOrNull()
    val limit = threshold.toIntOrNull()?.takeIf { it <= 99998 }
    if (remove && item != null) {
        if (cardActions.inline) {
            Text("Remove ${item.name} and its alert?")
            Row {
                TextButton({ remove = false }) { Text("Cancel") }
                Button({ book.remove(item); close() }) { Text("Remove") }
            }
            return
        }
        AlertDialog({ remove = false }, title = { Text("Remove ${item.name}?") },
            text = { Text("This deletes the saved count and clears its alert.") },
            confirmButton = { Button({ book.remove(item); close() }) { Text("Remove") } },
            dismissButton = { TextButton({ remove = false }) { Text("Cancel") } })
        return
    }
    MarketDialog(if (item == null) "New supply" else "Edit supply",icons.Inventory2,close) {
        OutlinedTextField(name,{ if (it.length <= 48) name = it },Modifier.fillMaxWidth().testTag("supplyName"),
            singleLine = true,label = { Text("Item name") },placeholder = { Text("Kitchen rolls") },isError = duplicate)
        if (duplicate) Text("That item is already on your list.",color = colors.error)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(count,{ if (it.validDigits()) count = it },Modifier.weight(1f).testTag("supplyCount"),
                singleLine = true, label = { Text("Remaining") },keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(threshold,{ if (it.validDigits()) threshold = it },Modifier.weight(1f).testTag("supplyLimit"),
                singleLine = true, label = { Text("Low at") }, isError = threshold.isNotEmpty() && limit == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        Text(if (limit == null) "Choose a threshold from 0 to 99,998." else "Marked low at $limit or fewer.",
            color = colors.onSurfaceVariant)
        Toggle("Low-stock notifications",alerts) { alerts = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item != null) TextButton({ remove = true }) { Text("Remove item", color = colors.error) }
            Spacer(Modifier.weight(1f))
            Button({
                val supply = item ?: Supply(name.trim(),requireNotNull(qty),requireNotNull(limit))
                book.save(supply.copy(name = name.trim(), count = requireNotNull(qty), threshold = requireNotNull(limit), alerts = alerts))
                saved()
            }, enabled = name.isNotBlank() && !duplicate && qty != null && limit != null) { Text("Save item") }
        }
    }
}

private fun String.validDigits() = length <= 5 && all { it in '0'..'9' }
