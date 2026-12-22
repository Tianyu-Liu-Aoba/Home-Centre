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


fun dayPeriod(hour: Int) = when (hour) {
    in 5..11 -> "morning"
    in 12..16 -> "afternoon"
    in 17..21 -> "evening"
    else -> "tonight"
}

private data class Idea(val title:String, val icon:ImageVector, val open:()->Unit)

@Composable fun Suggestions() {
    val h = hub
    val hour = localTime(h.now).hour
    val period = dayPeriod(hour)
    val title = if (period == "tonight") "For tonight" else "For this $period"
    val active = h.timer.end != 0L || h.timer.left != h.timer.duration
    val timer = Idea(if (active) "Timer  ·  ${h.timer.display(h.now)}" else "Kitchen timer", icons.Timer) { h.sheet = Sheet.TIMER }
    val saved = Idea("Recipes & notes",icons.MenuBook) { h.tab = Tab.SAVED }
    val agent = Idea("Ask an agent",icons.AutoAwesome) { h.tab = Tab.AGENT }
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
            h.sheet = Sheet.TIMER
        })
        if (period == "tonight") add(Idea("Dim the display",icons.Bedtime) { h.brightness = .1f })
        if (h.clips.isNotEmpty()) {
            val recent = h.clips.first()
            add(Idea(recent.title, icons.Bookmark) { h.selection = recent; h.sheet = Sheet.READ })
        }
        if (!active && hour !in 8..16) add(timer)
        add(saved)
        add(agent)
        add(Idea("Phone remote", icons.QrCode2) { h.sheet = Sheet.PAIR })
    }.distinctBy { it.title }.take(3)
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icons.AutoAwesome,null,tint = mint)
            Spacer(Modifier.width(10.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 21.sp)
        }
        suggestions.forEachIndexed { index, idea ->
            val shade = listOf(mint,peach,sky)[index]
            Row(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp))
                .background(shade.copy(.105f)).clickable { idea.open() }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(46.dp),contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { flower(listOf(9,4,6)[index],shade,.068f) }
                    Icon(idea.icon,null,tint = ink,modifier = Modifier.size(23.dp))
                }
                Text(idea.title,Modifier.weight(1f),fontSize = 17.sp,fontWeight = FontWeight.Medium,
                    maxLines = 1,overflow = TextOverflow.Ellipsis)
                Icon(icons.ArrowOutward, null,tint = shade,modifier = Modifier.size(20.dp))
            }
        }
    }
}
