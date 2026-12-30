package dev.homecentre

import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.semantics.*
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


fun dayPeriod(hour: Int) = when (hour) {
    in 5..11 -> "morning"
    in 12..16 -> "afternoon"
    in 17..21 -> "evening"
    else -> "tonight"
}

private data class Idea(val title:String, val icon:ImageVector, val open:()->Unit)

@Composable fun Suggestions() {
    val nav = cardActions
    val h = hub
    val hour = localTime(h.now).hour
    val period = dayPeriod(hour)
    val title = if (period == "tonight") "For tonight" else "For this $period"
    val active = h.timer.end != 0L || h.timer.left != h.timer.duration
    val timer = Idea(if (active) "Timer  ·  ${h.timer.display(h.now)}" else "Kitchen timer", icons.Timer) { nav.open(Sheet.TIMER) }
    val saved = Idea("Recipes & notes",icons.MenuBook) { nav.open(Tab.SAVED) }
    val agent = Idea("Ask an agent",icons.AutoAwesome) { nav.open(Tab.AGENT) }
    val scenes = h.devices.filter { it.kind == "scene" && it.available }
    val scene = scenes.firstOrNull { it.label.contains(period, true) } ?: scenes.firstOrNull()
    val suggestions = buildList {
        if(active) add(timer)
        if (scene != null && h.status.isEmpty()) add(Idea("Run ${scene.label}",icons.Lightbulb) {
            if (!h.busy) h.sync(scene) else h.tell("Updating devices…")
        })
        if (hour in 11..13 || hour in 17..19) add(saved)
        if (hour in 8..16 && !active) add(Idea("Focus for 25 minutes", icons.SelfImprovement) {
            h.schedule(Countdown(1500000).toggle(System.currentTimeMillis()))
            nav.open(Sheet.TIMER)
        })
        if (period == "tonight") add(Idea("Dim the display",icons.Bedtime) { h.brightness = .1f })
        if (h.clips.isNotEmpty()) {
            val recent = h.clips.first()
            add(Idea(recent.title, icons.Bookmark) { nav.open(Sheet.READ,recent) })
        }
        if (!active) add(timer)
        add(saved)
        add(agent)
        add(Idea("Phone remote", icons.QrCode2) { nav.open(Sheet.PAIR) })
        add(Idea("Smart devices", icons.Home) { nav.open(Tab.DEVICES) })
        add(Idea("Calendars", icons.CalendarMonth) { nav.open(Sheet.CALENDARS) })
        scenes.filter { it != scene && h.status.isEmpty() }.forEach { other ->
            add(Idea("Run ${other.label}", icons.AutoAwesome) { h.sync(other) })
        }
    }.distinctBy { it.title }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Emblem(icons.AutoAwesome,36.dp,mint,ink)
            Spacer(Modifier.width(10.dp))
            Text(title, Modifier.weight(1f), fontFamily = headingFamily, fontWeight = FontWeight.SemiBold.adjusted(), fontSize = 21.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val more = list.canScrollForward
            IconButton({
                scope.launch {
                    list.animateScrollToItem(if (more) (list.firstVisibleItemIndex + 3).coerceAtMost(suggestions.lastIndex) else 0)
                }
            }, Modifier.size(32.dp)) {
                Icon(if (more) icons.ExpandMore else icons.ExpandLess,
                    if (more) "More recommendations" else "First recommendations", tint = sky)
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val itemHeight = ((maxHeight - 20.dp) / 3f).coerceIn(62.dp,110.dp)
            LazyColumn(Modifier.fillMaxSize().semantics { contentDescription = "Recommendations" }, state = list,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(suggestions) { i, idea ->
                    val index = i % 3
                    val shade = listOf(mint,peach,sky)[index]
                    Row(Modifier.fillMaxWidth().height(itemHeight).clip(RoundedCornerShape(24.dp))
                        .background(shade.copy(.105f)).widgetSurface { idea.open() }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(46.dp),contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize()) { flower(listOf(9,4,6)[index],shade,.068f) }
                            Icon(idea.icon,null,tint = ink,modifier = Modifier.size(23.dp))
                        }
                        Text(idea.title,Modifier.weight(1f),fontSize = 17.sp,fontWeight = FontWeight.Medium.adjusted(),
                            maxLines = 1,overflow = TextOverflow.Ellipsis)
                        Icon(icons.ArrowOutward, null,tint = shade,modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
