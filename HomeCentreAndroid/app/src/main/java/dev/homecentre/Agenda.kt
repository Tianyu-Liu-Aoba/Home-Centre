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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

class Agenda(store: Household, member: Member, private val scope: CoroutineScope) {
    private val files = CalendarFiles(store,member)
    var calendars by mutableStateOf(emptyList<CalendarFeed>())
        private set
    var selected by mutableStateOf<Pair<String,Appointment>?>(null)
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
    private var job: Job? = null
    fun cancel() = job?.cancel()
    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        job = scope.launch {
            try { block() }
            catch (e: Exception) {
                ensureActive()
                message = when (e) {
                    is ServiceError -> e.message.orEmpty()
                    is java.io.IOException -> "Couldn’t open this calendar. Check the file or connection."
                    else -> "Choose a valid iCalendar file up to 5 MiB or a private HTTPS or webcal link."
                }
            } finally { busy = false }
        }
    }
    fun refresh(force: Boolean = false) = run {
        if (calendars.isEmpty()) calendars = withContext(Dispatchers.IO) { files.list(false,true) }
        calendars = withContext(Dispatchers.IO) { files.list(force) }
        if (calendars.any { it.stale }) message = "Some calendars couldn’t refresh. Showing any saved events."
    }
    fun add(label: String, url: String, content: (() -> String)? = null) = run {
        calendars = withContext(Dispatchers.IO) {
            files.add(label,url,content?.invoke())
            files.list(false,true)
        }
        message = "Calendar saved"
    }
    fun remove(feed: CalendarFeed) = run {
        withContext(Dispatchers.IO) { files.remove(feed.id) }
        calendars = calendars - feed
    }
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM")

@Composable fun AgendaWidget(modifier: Modifier) {
    val nav = cardActions
    val h = hub
    val agenda = h.agenda
    val minute = h.now / 60000L
    val zone = ZoneId.systemDefault()
    val events = remember(agenda.calendars,minute,zone) {
        agenda.calendars.flatMap { cal -> cal.events.map { cal.name to it } }
            .filter { (_,event) -> maxOf(event.end,event.start).toEpochMilli() >= minute*60000 }
            .sortedBy { it.second.start }
    }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Emblem(icons.CalendarMonth,36.dp,sky,ink)
            Spacer(Modifier.width(10.dp))
            Text("Upcoming",Modifier.weight(1f),fontFamily = headingFamily,fontSize = 21.sp,fontWeight = FontWeight.SemiBold.adjusted())
            if (agenda.calendars.any { it.stale }) Icon(icons.CloudOff,"Showing saved events",tint = peach)
            if (agenda.busy) CircularProgressIndicator(Modifier.size(20.dp),color = sky,strokeWidth = 2.dp)
            IconButton({ nav.open(Sheet.CALENDARS) }) { Icon(icons.Add, "Manage calendars") }
        }
        if (events.isEmpty()) {
            Row(Modifier.weight(1f).fillMaxWidth().clip(round).widgetSurface { nav.open(Sheet.CALENDARS) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(66.dp),contentAlignment = Alignment.Center) {
                    val accent = sky
                    Canvas(Modifier.fillMaxSize()) { flower(6,accent,.065f) }
                    Icon(icons.EventNote,null,Modifier.size(32.dp),tint = ink)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val empty = agenda.calendars.isEmpty()
                    Text(if (empty) "Add a calendar" else "No upcoming events",fontWeight = FontWeight.Medium.adjusted(),fontSize = 21.sp)
                    Text(if (empty) "Subscribe with a link or import an .ics file" else "Nothing in the next 90 days",color = sky)
                }
            }
        } else LazyColumn(Modifier.weight(1f)) {
            items(events) { pair ->
                val item = pair.second
                val start = item.start.atZone(zone)
                val date = start.toLocalDate()
                val today = localTime(minute*60000L).toLocalDate()
                val day = when(date) {
                    today -> "Today"
                    today.plusDays(1) -> "Tomorrow"
                    else -> start.format(dayFormat)
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).widgetSurface {
                    agenda.selected = pair
                    nav.open(Sheet.EVENT)
                }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(5.dp,40.dp).background(mint,CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(item.name,fontWeight = FontWeight.SemiBold.adjusted(),fontSize = 18.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        Text("$day  ·  ${pair.first}",color = sky,fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    }
                    Text(if(item.allDay) "All day" else start.format(clockFormat),color = mint)
                }
            }
        }
    }
}

@Composable fun EventDetails() {
    val nav = cardActions
    val h = hub
    val (label,item) = h.agenda.selected ?: return
    val zone = ZoneId.systemDefault()
    val start = item.start.atZone(zone)
    val end = item.end.atZone(zone)
    Text(item.name, fontWeight = FontWeight.SemiBold.adjusted(),fontSize = 24.sp)
    Text(label, color = colors.primary)
    val fmt = DateTimeFormatter.ofPattern(if(item.allDay) "EEE d MMM yyyy" else "EEE d MMM yyyy, HH:mm")
    Text(start.format(fmt) + if (item.allDay) " · All day" else "")
    val last = if (item.allDay) end.minusDays(1) else end
    if (last > start) Text("Until ${last.format(fmt)}")
    if (item.location.isNotBlank()) Text(item.location)
    TextButton({ nav.open(Sheet.CALENDARS) }) { Text("Manage calendars") }
}

@Composable fun CalendarSettings() {
    val h = hub
    val resolver = activity.contentResolver
    val agenda = h.agenda
    var label by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if(file != null) agenda.add(label,"") { readCalendar(requireNotNull(resolver.openInputStream(file))) }
    }
    LaunchedEffect(agenda.message) {
        if (agenda.message == "Calendar saved") { url = ""; label = "" }
    }
    Text("Events for ${h.member.name}. Anyone who selects this profile can see them.")
    if (agenda.calendars.isNotEmpty()) {
        agenda.calendars.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name,fontWeight = FontWeight.SemiBold.adjusted())
                    val kind = if (item.subscribed) "Subscription" else "Import"
                    Text(if(item.stale) "Refresh failed · saved events only" else
                        "$kind · ${localTime(item.updated).format(DateTimeFormatter.ofPattern("d MMM HH:mm"))}",fontSize = 13.sp)
                }
                TextButton({
                    if(confirm == item.id) { agenda.remove(item); confirm = "" } else confirm = item.id
                },enabled = !agenda.busy) { Text(if(confirm == item.id) "Confirm" else "Remove", color = colors.error) }
            }
        }
        if(agenda.calendars.any { it.subscribed }) TextButton({ agenda.refresh(true) },enabled = !agenda.busy) {
            Text("Refresh subscriptions")
        }
        HorizontalDivider()
    }
    if (agenda.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (agenda.message.isNotEmpty()) Text(agenda.message)
    OutlinedTextField(label,{ label = it.take(70) },Modifier.fillMaxWidth(),singleLine = true,label = { Text("Name (optional)") })
    OutlinedTextField(url,{ url = it.trim().take(4096) },Modifier.fillMaxWidth(),singleLine = true,
        label = { Text("HTTPS or webcal link") }, visualTransformation = PasswordVisualTransformation())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ agenda.add(label,url) },enabled = !agenda.busy && url.isNotBlank()) { Text("Subscribe") }
        OutlinedButton({ picker.launch(arrayOf("*/*")) },enabled = !agenda.busy) { Text("Import .ics") }
    }
    Text("Subscriptions update hourly while Home Centre is open. File imports are snapshots. Events are read-only.",style = MaterialTheme.typography.bodySmall)
}
