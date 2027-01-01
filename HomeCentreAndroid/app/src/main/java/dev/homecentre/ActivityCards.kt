package dev.homecentre

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal enum class LiveCard { TIMER, AGENT, NOTICES, SUGGESTIONS }

internal fun liveCards(timer: Countdown, now: Long, agent: Boolean, notices: Boolean): List<LiveCard> {
    val recent = timer.end != 0L && now - timer.end in 0L..89999L
    val urgent = recent || timer.running(now) && timer.remaining(now) <= 60000
    return buildList {
        if (urgent) add(LiveCard.TIMER)
        if (agent) add(LiveCard.AGENT)
        if (!urgent && (timer.running(now) || (timer.end == 0L && timer.left != timer.duration))) add(LiveCard.TIMER)
        if (notices) add(LiveCard.NOTICES)
        add(LiveCard.SUGGESTIONS)
    }
}

@Composable fun CardSettings() {
    val h = hub
    Toggle("Focus wall", h.focusMode, h::useFocusMode)
    Toggle("Adaptive cards", h.adaptive) {
        h.adaptive = it
        h.storage.setting(h.member, "fixedCards", !it)
    }
    NoticeOptions()
}

@Composable internal fun NoticeOptions() {
    val h = hub
    val ctx = activity
    if (h.focusMode || h.adaptive || h.layout.live == LiveCard.NOTICES || TileId.NOTICES in h.layout.order) {
        Toggle("Notification summaries", h.showNotices) {
            h.showNotices = it
            h.storage.setting(h.member, "showNotices", it)
        }
        if (h.showNotices) {
            Text("Shows app names and counts only. Message text stays hidden.",
                style = MaterialTheme.typography.bodyMedium)
            if (!h.music.allowed) TextButton({ ctx.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                Text("Allow notification access")
            }
        }
    }
}

@Composable internal fun ActivityCards(notices: Map<String,Int>, options: List<LiveCard>,
    current: LiveCard, select: (LiveCard) -> Unit) {
    if (options.size == 1 && current == LiveCard.SUGGESTIONS) return Suggestions()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            AnimatedContent(current, label = "Current activity", transitionSpec = {
                fadeIn() togetherWith fadeOut()
            }) { card ->
                when (card) {
                    LiveCard.SUGGESTIONS -> Suggestions()
                    LiveCard.TIMER -> TimerCard()
                    LiveCard.AGENT -> AgentCard()
                    LiveCard.NOTICES -> NoticesCard(notices)
                }
            }
        }
        if (options.size > 1) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.Center) {
            options.forEach { card ->
                val (name, icon) = when (card) {
                    LiveCard.TIMER -> "Timer card" to icons.Timer
                    LiveCard.AGENT -> "Agent card" to icons.AutoAwesome
                    LiveCard.NOTICES -> "Notification card" to icons.Notifications
                    LiveCard.SUGGESTIONS -> "Suggested actions" to icons.Widgets
                }
                val chosen = card == current
                IconButton({ select(card) }, Modifier.semantics { this.selected = chosen }) {
                    Box(Modifier.size(44.dp,34.dp).background(if (chosen) mint else frost.copy(.1f),CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(icon, name, tint = if (chosen) ink else frost, modifier = Modifier.size(21.dp))
                    }
                }
            }
        }
    }
}

@Composable private fun CardTitle(text: String, icon: ImageVector, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Emblem(icon,36.dp,mint,ink)
        Text(text, Modifier.weight(1f), fontFamily = headingFamily, fontWeight = FontWeight.SemiBold.adjusted(),
            fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(icons.OpenInFull, "Open $text", tint = sky, modifier = Modifier.size(20.dp))
    }
}

@Composable internal fun TimerCard(standalone: Boolean = false) {
    val nav = cardActions
    if (LocalFullWidget.current) return FullTimer()
    val h = hub
    val wall = nav.inline
    val padding = Modifier.padding(horizontal = if (wall) 12.dp else 24.dp, vertical = if (wall) 8.dp else 14.dp)
    if (h.timers.entries.isNotEmpty()) {
        Column(Modifier.fillMaxSize().then(padding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!standalone) CardTitle("Kitchen timer", icons.Timer) { nav.open(Sheet.TIMER) }
            TimerList(Modifier.weight(1f))
        }
        return
    }
    val timer = Countdown(h.timers.duration)
    val body = if (wall || standalone) Modifier.verticalScroll(rememberScrollState()) else Modifier
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val showRing = maxWidth >= 216.dp || !wall && !standalone
        Column(Modifier.fillMaxSize().then(body).then(padding),
            verticalArrangement = if (wall) Arrangement.spacedBy(8.dp,Alignment.CenterVertically)
                else Arrangement.SpaceEvenly) {
            if (standalone) {
                Text("Ready", color = mint, style = MaterialTheme.typography.titleMedium)
            } else {
                CardTitle("Kitchen timer", icons.Timer) { nav.open(Sheet.TIMER) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (showRing) Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator({ 1f }, Modifier.size(60.dp), color = mint,
                        strokeWidth = 6.dp, trackColor = frost.copy(.12f))
                    Icon(icons.Timer, null, tint = frost)
                }
                androidx.compose.foundation.text.BasicText(timer.display(0), Modifier.weight(1f),
                    style = MaterialTheme.typography.displayMedium.copy(fontFamily = numberFont, color = frost,
                        fontSize = if (wall) 30.sp else MaterialTheme.typography.displayMedium.fontSize),
                    maxLines = 1, autoSize = when {
                        standalone -> androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp,64.sp)
                        wall -> null
                        else -> androidx.compose.foundation.text.TextAutoSize.StepBased(16.sp,56.sp)
                    })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ h.startTimer(timer.duration) },
                    colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = ink)) {
                    Text("Start")
                }
                TextButton({ nav.open(Sheet.TIMER) }) { Text("Set time", color = frost) }
            }
        }
    }
}

@Composable internal fun TimerList(modifier: Modifier = Modifier, full: Boolean = false) {
    val h = hub
    val nav = cardActions
    val list = rememberLazyListState()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = list,
            userScrollEnabled = list.canScrollForward || list.canScrollBackward,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(h.timers.entries, key = { it.id }) { entry ->
                TimerRow(entry, Modifier.animateItem(), full)
            }
        }
        Button({ nav.open(Sheet.TIMER) }, colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = ink)) {
            Text("Add timer")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun TimerRow(entry: TimerEntry, modifier: Modifier = Modifier, full: Boolean = false) {
    val h = hub
    val timer = entry.countdown
    val now = h.now
    val remaining = timer.remaining(now)
    val running = timer.running(now)
    val finished = !running && timer.end > 0L
    val ringing = entry.id in TimerAlarmService.ringing
    val accent = if (remaining <= 60000L) peach else mint
    val (action, symbol) = when {
        ringing -> "Stop alarm for" to icons.Stop
        running -> "Pause" to icons.Pause
        finished -> "Repeat" to icons.Replay
        else -> "Resume" to icons.PlayArrow
    }
    val elapsed = ((timer.duration - remaining).toFloat() / timer.duration.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val progress = animateFloatAsState(elapsed, tween(durationMillis = 240), label = "Elapsed time")
    Column(modifier.fillMaxWidth().background(frost.copy(.08f), round).padding(vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry.label, fontWeight = FontWeight.Medium, color = frost, maxLines = 1)
                Text(timer.display(now), color = accent, fontFamily = numberFont,
                    fontSize = if (full) 42.sp else 25.sp, maxLines = 1)
                AnimatedVisibility(!running) {
                    Text(if (finished) "Time’s up" else "Paused", color = frost,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            IconButton({ if (ringing) TimerAlarmService.stop(entry.id) else h.toggleTimer(entry.id) },
                Modifier.semantics { contentDescription = "$action ${entry.label}" }) {
                AnimatedContent(symbol, transitionSpec = {
                    fadeIn(tween(150)) togetherWith fadeOut(tween(100))
                }, label = "Timer action") { icon ->
                    Icon(icon, null, tint = frost)
                }
            }
            IconButton({ h.removeTimer(entry.id) }) {
                Icon(icons.Close, "Remove ${entry.label}", tint = frost)
            }
        }
        LinearWavyProgressIndicator(
            progress = { progress.value },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp).height(12.dp)
                .semantics { contentDescription = "Elapsed time for ${entry.label}" },
            color = accent,
            trackColor = frost.copy(.16f),
            amplitude = { 1f },
            wavelength = 24.dp,
            waveSpeed = if (running) 20.dp else 0.dp
        )
    }
}

@Composable internal fun AgentCard() {
    val nav = cardActions
    if (LocalFullWidget.current) return Agent()
    val openChat = LocalExpandWidget.current ?: { nav.open(Tab.AGENT) }
    val h = hub
    Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        CardTitle("Agent", icons.AutoAwesome,openChat)
        if (h.asking) LinearProgressIndicator(Modifier.fillMaxWidth(), color = mint, trackColor = sky.copy(.15f))
        Text(if (h.asking) "Waiting for a response…" else if (h.reply.isEmpty()) "Ask an agent" else "Your response is ready",
            fontSize = 23.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row {
            Button(openChat, colors = ButtonDefaults.buttonColors(containerColor = mint, contentColor = ink)) {
                Text("Open chat")
            }
            if (h.asking) TextButton(h::cancelAgentReply) { Text("Stop", color = frost) }
        }
    }
}

@Composable internal fun NoticesCard(notices: Map<String,Int>) {
    val nav = cardActions
    val ctx = activity
    val h = hub
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CardTitle("Notifications  ·  ${notices.values.sum()}", icons.Notifications) { nav.open(Tab.SETTINGS) }
        if (notices.isEmpty()) Text(if (h.showNotices && h.music.allowed) "No new notifications"
            else "Open settings to enable notification summaries.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notices.keys.toList(), key = { it }) { pkg ->
                val label = remember(pkg) {
                    runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg,0)).toString() }
                        .getOrDefault(pkg.substringAfterLast('.'))
                }
                val launch = remember(pkg) { ctx.packageManager.getLaunchIntentForPackage(pkg) }
                Row(Modifier.fillMaxWidth().background(frost.copy(.1f), round)
                    .then(if (launch != null) Modifier.widgetSurface { ctx.launch(launch) } else Modifier).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(notices.getValue(pkg).toString(), color = mint, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable internal fun DeviceTile() {
    val nav = cardActions
    val h = hub
    Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CardTitle("Smart devices", icons.Home) { nav.open(Tab.DEVICES) }
        if (h.devices.isEmpty()) {
            Text(h.status.ifEmpty { "Manage lights, switches, fans and scenes." })
            Button({ nav.open(Tab.DEVICES) }) { Text("Open smart devices") }
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(h.devices, key = { it.id }) { item ->
                Row(Modifier.fillMaxWidth().background(if (item.state == "on") mint.copy(.24f) else frost.copy(.10f),round)
                    .then(if (item.available && !h.busy && h.status.isEmpty())
                        Modifier.widgetSurface { h.sync(item) } else Modifier).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(item.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (item.kind == "scene" && item.available) "Run scene" else item.state, color = mint)
                }
            }
        }
    }
}

@Composable internal fun SavedTile() {
    val nav = cardActions
    val h = hub
    if (nav.inline) return SavedItemsTile()
    Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CardTitle("Recipes & notes", icons.MenuBook) { nav.open(Tab.SAVED) }
        if (h.clips.isEmpty()) {
            Text("Save a recipe, link or note for ${h.member.name}.")
            Button({ nav.open(Sheet.CLIP) }) { Text("Add item") }
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(h.clips) { clip ->
                Text(clip.title, Modifier.fillMaxWidth().background(frost.copy(.1f),round)
                    .widgetSurface { nav.open(Sheet.READ,clip) }.padding(16.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
